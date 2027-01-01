package com.arsenal.web;

import com.arsenal.core.Attachment;
import com.arsenal.core.Attribute;
import com.arsenal.core.DerivedStats;
import com.arsenal.core.Modifier;
import com.arsenal.core.ScoreConfig;
import com.arsenal.core.Slot;
import com.arsenal.core.StatBlock;
import com.arsenal.core.Weapon;
import com.arsenal.engine.Issue;
import com.arsenal.engine.Removed;
import com.arsenal.engine.Scoring;
import com.arsenal.engine.StatResult;
import com.arsenal.engine.TraceRow;
import com.arsenal.repo.DataLoader;
import com.arsenal.service.ArsenalService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 领域对象 → 接口 JSON 的视图转换。
 *
 * <p>刻意让领域对象"不知道 JSON 的存在"：领域类上没有 Jackson 注解、没有 getter 命名约束，
 * 接口字段名和顺序完全由这里控制。这样改接口不会牵动领域模型，也不会因为某个字段改名
 * 就把存档格式弄坏——这在装备系统里尤其重要，因为方案是要长期存的。
 */
public final class Views {

    private Views() {
    }

    public static Map<String, Object> attribute(Attribute a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id());
        m.put("name", a.displayName());
        m.put("unit", a.unit());
        m.put("higherIsBetter", a.higherIsBetter());
        m.put("decimals", a.decimals());
        m.put("min", a.min());
        m.put("max", a.max());
        return m;
    }

    public static Map<String, Object> statBlock(StatBlock s) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Attribute a : Attribute.values()) {
            m.put(a.id(), s.get(a));
        }
        return m;
    }

    public static Map<String, Object> modifier(Modifier m) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("attr", m.attribute().id());
        out.put("op", m.op().name());
        out.put("value", m.value());
        return out;
    }

    public static Map<String, Object> attachment(Attachment a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id());
        m.put("name", a.name());
        m.put("kind", a.kind());
        m.put("description", a.description());
        m.put("caliber", a.caliber());
        m.put("fits", List.copyOf(a.fits()));
        m.put("tags", List.copyOf(a.tags()));
        m.put("conflictTags", List.copyOf(a.conflictTags()));
        m.put("price", a.price());
        List<Map<String, Object>> mods = new ArrayList<>();
        for (Modifier mod : a.modifiers()) {
            mods.add(modifier(mod));
        }
        m.put("mods", mods);
        return m;
    }

    public static Map<String, Object> slot(Slot s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.id());
        m.put("name", s.name());
        m.put("kind", s.kind());
        m.put("required", s.required());
        if (s.gate() == null) {
            m.put("gate", null);
        } else {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("slotId", s.gate().slotId());
            g.put("requiredTag", s.gate().requiredTag());
            m.put("gate", g);
        }
        return m;
    }

    public static Map<String, Object> weapon(Weapon w) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", w.id());
        m.put("name", w.name());
        m.put("category", w.category());
        m.put("caliber", w.caliber());
        m.put("tags", List.copyOf(w.tags()));
        m.put("price", w.price());
        m.put("description", w.description());
        m.put("base", statBlock(w.base()));
        List<Map<String, Object>> slots = new ArrayList<>();
        for (Slot s : w.slots()) {
            slots.add(slot(s));
        }
        m.put("slots", slots);
        m.put("defaultBuild", new LinkedHashMap<>(w.defaultBuild()));
        return m;
    }

    public static Map<String, Object> scoreConfig(ScoreConfig cfg) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ScoreConfig.ScoreItem it : cfg.items()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", it.key());
            m.put("label", it.label());
            m.put("weight", it.weight());
            m.put("start", it.start());
            m.put("end", it.end());
            items.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        return out;
    }

    public static Map<String, Object> catalog(DataLoader.LoadedData d) {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> attrs = new ArrayList<>();
        for (Attribute a : Attribute.values()) {
            attrs.add(attribute(a));
        }
        m.put("attributes", attrs);

        List<Map<String, Object>> weapons = new ArrayList<>();
        for (Weapon w : d.weapons()) {
            weapons.add(weapon(w));
        }
        m.put("weapons", weapons);

        List<Map<String, Object>> atts = new ArrayList<>();
        for (Attachment a : d.attachments().values()) {
            atts.add(attachment(a));
        }
        m.put("attachments", atts);
        m.put("scoring", scoreConfig(d.scoreConfig()));
        return m;
    }

    public static Map<String, Object> issue(Issue i) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("severity", i.severity().name());
        m.put("code", i.code());
        m.put("slotId", i.slotId());
        m.put("message", i.message());
        return m;
    }

    public static Map<String, Object> removed(Removed r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("slotId", r.slotId());
        m.put("attachmentId", r.attachmentId());
        m.put("code", r.code());
        m.put("message", r.message());
        return m;
    }

    public static Map<String, Object> evaluation(ArsenalService.Evaluation e) {
        StatResult r = e.result();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("weaponId", e.weaponId());
        m.put("slots", new LinkedHashMap<>(e.slots()));
        m.put("valid", e.valid());
        m.put("budget", e.budget());
        m.put("totalPrice", r.totalPrice());

        List<Map<String, Object>> issues = new ArrayList<>();
        for (Issue i : e.issues()) {
            issues.add(issue(i));
        }
        m.put("issues", issues);

        List<Map<String, Object>> removed = new ArrayList<>();
        for (Removed rm : e.removed()) {
            removed.add(removed(rm));
        }
        m.put("removed", removed);

        m.put("base", statBlock(r.baseStats()));
        m.put("stats", statBlock(r.stats()));

        List<Map<String, Object>> trace = new ArrayList<>();
        for (TraceRow t : r.trace()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("attribute", t.attribute().id());
            row.put("base", t.base());
            row.put("addSum", t.addSum());
            row.put("pctAddSum", t.pctAddSum());
            row.put("pctMul", t.pctMul());
            row.put("overridden", t.overridden());
            row.put("setValue", t.setValue());
            row.put("preClamp", t.preClamp());
            row.put("finalValue", t.finalValue());
            row.put("clamped", t.clamped());
            trace.add(row);
        }
        m.put("trace", trace);

        DerivedStats d = r.derived();
        Map<String, Object> derived = new LinkedHashMap<>();
        derived.put("burstDps", d.burstDps());
        derived.put("sustainedDps", d.sustainedDps());
        derived.put("recoilTotal", d.recoilTotal());
        m.put("derived", derived);

        m.put("score", r.score());

        List<Map<String, Object>> breakdown = new ArrayList<>();
        for (Scoring.ScoreLine line : r.scoreBreakdown()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", line.key());
            row.put("label", line.label());
            row.put("value", line.value());
            row.put("subScore", line.subScore());
            row.put("weight", line.weight());
            row.put("contribution", line.contribution());
            breakdown.add(row);
        }
        m.put("scoreBreakdown", breakdown);
        return m;
    }

    public static List<Map<String, Object>> options(List<ArsenalService.SlotOption> opts) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ArsenalService.SlotOption o : opts) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("attachmentId", o.attachmentId());
            m.put("ok", o.ok());
            List<Map<String, Object>> issues = new ArrayList<>();
            for (Issue i : o.issues()) {
                issues.add(issue(i));
            }
            m.put("issues", issues);
            out.add(m);
        }
        return out;
    }
}
