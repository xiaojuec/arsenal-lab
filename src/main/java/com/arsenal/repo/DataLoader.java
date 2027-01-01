package com.arsenal.repo;

import com.arsenal.core.Attachment;
import com.arsenal.core.Attribute;
import com.arsenal.core.Modifier;
import com.arsenal.core.Op;
import com.arsenal.core.ScoreConfig;
import com.arsenal.core.Slot;
import com.arsenal.core.StatBlock;
import com.arsenal.core.Weapon;
import com.arsenal.core.WeaponBuild;
import com.arsenal.engine.BuildValidator;
import com.arsenal.engine.Issue;
import com.arsenal.engine.Scoring;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 配表加载器：把 JSON 转成领域对象，并在<b>启动期</b>做完整性校验。
 *
 * <h2>为什么一定要在启动期校验配表</h2>
 * 配表错误是最常见的线上事故来源：配件 id 拼错、引用了不存在的槽位、弹匣口径写错……
 * 如果等到玩家点上那个配件才炸，问题已经到线上了。这里把所有能提前发现的问题
 * 一次性收集成清单抛出，服务直接起不来——宁可启动失败，也不要带病运行。
 *
 * <p>校验分两层：<b>结构层</b>（字段缺失、枚举值非法、id 重复）在转换时抛错；
 * <b>语义层</b>（默认方案是否能装得上、评分 key 是否存在）在全部加载完后统一验证。
 *
 * <p>支持从外部目录加载（{@code --data ./data}），方便改数据不重新打包；
 * 目录里没有的文件回退到 jar 内置配表。
 */
public final class DataLoader {

    private static final String[] FILES = {"config.json", "weapons.json", "attachments.json"};

    private DataLoader() {
    }

    public record LoadedData(List<Weapon> weapons, Map<String, Attachment> attachments, ScoreConfig scoreConfig) {
    }

    public static LoadedData load(Path dataDir) {
        ObjectMapper mapper = new ObjectMapper()
                // 配表里多写字段不应该导致崩服（向前兼容），未知字段直接忽略
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        List<String> errors = new ArrayList<>();
        try {
            Dtos.ConfigDto cfg = mapper.readValue(read("config.json", dataDir), Dtos.ConfigDto.class);
            List<Dtos.WeaponDto> weaponDtos = mapper.readValue(read("weapons.json", dataDir),
                    mapper.getTypeFactory().constructCollectionType(List.class, Dtos.WeaponDto.class));
            List<Dtos.AttachmentDto> attDtos = mapper.readValue(read("attachments.json", dataDir),
                    mapper.getTypeFactory().constructCollectionType(List.class, Dtos.AttachmentDto.class));

            Map<String, Attachment> attachments = buildAttachments(attDtos, errors);
            List<Weapon> weapons = buildWeapons(weaponDtos, cfg, attachments, errors);
            ScoreConfig scoreConfig = buildScoreConfig(cfg, errors);

            checkDefaultBuilds(weapons, attachments, errors);

            if (!errors.isEmpty()) {
                throw new DataLoadException("配表校验失败（共 " + errors.size() + " 处）：\n  - "
                        + String.join("\n  - ", errors));
            }
            return new LoadedData(List.copyOf(weapons), attachments, scoreConfig);
        } catch (IOException e) {
            throw new DataLoadException("读取配表失败: " + e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------ 结构层转换

    private static Map<String, Attachment> buildAttachments(List<Dtos.AttachmentDto> dtos, List<String> errors) {
        Map<String, Attachment> map = new LinkedHashMap<>();
        for (Dtos.AttachmentDto d : dtos) {
            String who = d.id == null ? "(缺少 id)" : d.id;
            try {
                if (d.id == null || d.id.isBlank()) {
                    throw new IllegalArgumentException("缺少 id");
                }
                if (map.containsKey(d.id)) {
                    throw new IllegalArgumentException("id 重复");
                }
                List<Modifier> mods = new ArrayList<>();
                if (d.mods != null) {
                    for (Dtos.ModifierDto m : d.mods) {
                        if (m.value == null) {
                            throw new IllegalArgumentException("修改器缺少 value: " + m.attr);
                        }
                        mods.add(new Modifier(Attribute.byId(m.attr), Op.valueOf(m.op), m.value));
                    }
                }
                map.put(d.id, new Attachment(
                        d.id, d.name, d.kind, d.description, d.caliber,
                        toSet(d.fits), toSet(d.tags), toSet(d.conflictTags),
                        mods, d.price == null ? 0 : d.price));
            } catch (Exception e) {
                errors.add("配件 " + who + "：" + e.getMessage());
            }
        }
        return map;
    }

    private static List<Weapon> buildWeapons(List<Dtos.WeaponDto> dtos, Dtos.ConfigDto cfg,
                                             Map<String, Attachment> attachments, List<String> errors) {
        List<Weapon> weapons = new ArrayList<>();
        Map<String, Dtos.SlotTemplateDto> templates = cfg.slotTemplates == null ? Map.of() : cfg.slotTemplates;

        // 配件 kind 必须有槽位模板能接住，否则这个配件永远装不上去（多半是配表笔误）
        java.util.Set<String> slotKinds = new LinkedHashSet<>();
        templates.values().forEach(t -> slotKinds.add(t.kind));
        for (Attachment a : attachments.values()) {
            if (!slotKinds.contains(a.kind())) {
                errors.add("配件 " + a.id() + "：kind=" + a.kind() + " 没有任何槽位模板与之对应");
            }
        }

        java.util.Set<String> ids = new LinkedHashSet<>();
        for (Dtos.WeaponDto d : dtos) {
            String who = d.id == null ? "(缺少 id)" : d.id;
            try {
                if (d.id == null || d.id.isBlank()) {
                    throw new IllegalArgumentException("缺少 id");
                }
                if (!ids.add(d.id)) {
                    throw new IllegalArgumentException("id 重复");
                }
                if (d.slots == null || d.slots.isEmpty()) {
                    throw new IllegalArgumentException("没有定义槽位");
                }
                List<Slot> slots = new ArrayList<>();
                for (String slotId : d.slots) {
                    Dtos.SlotTemplateDto t = templates.get(slotId);
                    if (t == null) {
                        throw new IllegalArgumentException("引用了未定义的槽位模板: " + slotId);
                    }
                    Slot.Gate gate = t.gate == null ? null : new Slot.Gate(t.gate.slotId, t.gate.requiredTag);
                    slots.add(new Slot(slotId, t.name, t.kind, t.required, gate));
                }
                Map<Attribute, Double> baseMap = new EnumMap<>(Attribute.class);
                if (d.base != null) {
                    for (Map.Entry<String, Double> e : d.base.entrySet()) {
                        baseMap.put(Attribute.byId(e.getKey()), e.getValue());
                    }
                }
                weapons.add(new Weapon(
                        d.id, d.name, d.category, d.caliber, toSet(d.tags),
                        StatBlock.of(baseMap), List.copyOf(slots),
                        d.defaultBuild == null ? Map.of() : new LinkedHashMap<>(d.defaultBuild),
                        d.description, d.price == null ? 0 : d.price));
            } catch (Exception e) {
                errors.add("枪械 " + who + "：" + e.getMessage());
            }
        }
        return weapons;
    }

    private static ScoreConfig buildScoreConfig(Dtos.ConfigDto cfg, List<String> errors) {
        List<ScoreConfig.ScoreItem> items = new ArrayList<>();
        if (cfg.scoring != null) {
            for (Dtos.ScoreItemDto s : cfg.scoring) {
                if (!Scoring.KNOWN_METRICS.contains(s.key)) {
                    errors.add("评分项 " + s.key + "：未知指标（可选：" + Scoring.KNOWN_METRICS + "）");
                    continue;
                }
                if (s.weight < 0) {
                    errors.add("评分项 " + s.key + "：权重不能为负");
                    continue;
                }
                items.add(new ScoreConfig.ScoreItem(s.key, s.label, s.weight, s.start, s.end));
            }
        }
        return new ScoreConfig(items);
    }

    /**
     * 语义层校验：出厂默认方案必须完全合法。这是最容易出错的地方——策划改了枪械基础属性
     * 或配件约束，却没同步改默认方案，结果玩家一进改枪界面就满屏红字。
     */
    private static void checkDefaultBuilds(List<Weapon> weapons, Map<String, Attachment> attachments,
                                           List<String> errors) {
        BuildValidator validator = new BuildValidator(attachments);
        for (Weapon w : weapons) {
            WeaponBuild build = WeaponBuild.of(w.id(), w.defaultBuild());
            for (String attId : build.asMap().values()) {
                if (!attachments.containsKey(attId)) {
                    errors.add("枪械 " + w.id() + " 的默认方案引用了不存在的配件: " + attId);
                }
            }
            BuildValidator.NormalizeResult nr = validator.normalize(w, build);
            if (!nr.removed().isEmpty()) {
                for (var r : nr.removed()) {
                    errors.add("枪械 " + w.id() + " 的默认方案不合法 [" + r.slotId() + "=" + r.attachmentId()
                            + "]：" + r.message());
                }
            }
            for (Issue issue : validator.validate(w, nr.build(), 0)) {
                if (issue.severity() == com.arsenal.engine.Severity.ERROR) {
                    errors.add("枪械 " + w.id() + " 的默认方案不完整：" + issue.message());
                }
            }
        }
    }

    // ------------------------------------------------------------ 工具

    private static java.util.Set<String> toSet(List<String> list) {
        return list == null ? java.util.Set.of() : new LinkedHashSet<>(list);
    }

    private static String read(String name, Path dir) throws IOException {
        if (dir != null) {
            Path p = dir.resolve(name);
            if (Files.isRegularFile(p)) {
                return Files.readString(p, StandardCharsets.UTF_8);
            }
        }
        try (InputStream in = DataLoader.class.getResourceAsStream("/data/" + name)) {
            if (in == null) {
                throw new FileNotFoundException("找不到配表 " + name + "（classpath:/data/ 与外部目录均未找到）");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** 配表加载失败。继承 RuntimeException，让启动流程直接中断。 */
    public static class DataLoadException extends RuntimeException {
        public DataLoadException(String message) {
            super(message);
        }

        public DataLoadException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
