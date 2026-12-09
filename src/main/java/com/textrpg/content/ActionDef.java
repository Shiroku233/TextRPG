package com.textrpg.content;

/**
 * 一个动作的元数据。
 *
 * @param key         动词名，必须与规则里的 {@code action} 一致
 * @param label       中文名，用于提示
 * @param needsTarget 是否需要目标
 * @param itemMode    是否需要物品：不需要 / 可选 / 必须
 */
public record ActionDef(String key, String label, boolean needsTarget, ItemMode itemMode) {

    public ActionDef {
        if (itemMode == null) {
            itemMode = ItemMode.NONE;
        }
    }

    /** 输入用法，如 {@code attack [物品] <目标>}。 */
    public String usage() {
        StringBuilder sb = new StringBuilder(key);
        switch (itemMode) {
            case OPTIONAL -> sb.append(" [物品]");
            case REQUIRED -> sb.append(" <物品>");
            case NONE -> {
                // 不加
            }
        }
        if (needsTarget) {
            sb.append(" <目标>");
        }
        return sb.toString();
    }
}
