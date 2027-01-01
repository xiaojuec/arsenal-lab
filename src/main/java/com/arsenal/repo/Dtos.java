package com.arsenal.repo;

import java.util.List;
import java.util.Map;

/**
 * 配表 DTO —— 与 JSON 文件结构一一对应，只负责"搬运数据"，不承载任何逻辑。
 *
 * <p>为什么不让领域模型直接用 Jackson 反序列化？因为领域模型一旦加上序列化注解，
 * 就绑定了具体的格式库，之后想换 YAML、想导表、想加字段校验都会受制于它。
 * 多写一层 DTO 的代价是几十行样板代码，换来的是领域层保持干净、以及
 * "JSON 里写错了能在加载时定位到具体配件与字段"的能力。
 */
public final class Dtos {

    private Dtos() {
    }

    // ------------------------------------------------------------ config.json

    public static class ConfigDto {
        public Map<String, SlotTemplateDto> slotTemplates;
        public List<ScoreItemDto> scoring;
    }

    public static class SlotTemplateDto {
        public String name;
        public String kind;
        public boolean required;
        public GateDto gate;
    }

    public static class GateDto {
        public String slotId;
        public String requiredTag;
    }

    public static class ScoreItemDto {
        public String key;
        public String label;
        public double weight;
        public double start;
        public double end;
    }

    // ------------------------------------------------------------ weapons.json

    public static class WeaponDto {
        public String id;
        public String name;
        public String category;
        public String caliber;
        public List<String> tags;
        public Integer price;
        public String description;
        public Map<String, Double> base;
        public List<String> slots;
        public Map<String, String> defaultBuild;
    }

    // ------------------------------------------------------------ attachments.json

    public static class AttachmentDto {
        public String id;
        public String name;
        public String kind;
        public String description;
        public String caliber;
        public List<String> fits;
        public List<String> tags;
        public List<String> conflictTags;
        public List<ModifierDto> mods;
        public Integer price;
    }

    public static class ModifierDto {
        /** 对应 {@code Attribute.id}，例如 "recoilV"。 */
        public String attr;
        /** ADD / PCT_ADD / PCT_MUL / SET。 */
        public String op;
        public Double value;
    }
}
