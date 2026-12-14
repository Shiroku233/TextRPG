package com.textrpg.core.model.action;

/**
 * 一个动作的元数据。
 *
 * @param key         动词名，必须与规则里的 {@code action} 一致
 * @param label       中文名，用于提示
 * @param needsTarget 是否需要目标
 * @param itemMode    是否需要物品：不需要 / 可选 / 必须
 * @param extra       目标之后的额外一个参数的名字，例如命名动作的"新名字"；没有则为 null
 * @param cost        执行一次消耗多少秒；缺省 0（不花时间）
 * @param internal    是否只给引擎/AI 用；内部动作不出现在玩家的命令表里
 */
public record ActionDef(String key, String label, boolean needsTarget,
                        ItemMode itemMode, String extra, int cost, boolean internal) {

    public ActionDef {
        if (itemMode == null) {
            itemMode = ItemMode.NONE;
        }
        if (cost < 0) {
            cost = 0;
        }
    }

    /** 输入用法，如 {@code attack [物品-]<目标>}。 */
    public String usage() {
        StringBuilder sb = new StringBuilder(key);
        if (itemMode != ItemMode.NONE && needsTarget) {
            // 物品与目标合成一个词，用 "-" 分隔：匕首-哥布林
            sb.append(itemMode == ItemMode.OPTIONAL ? " [物品-]" : " <物品>-");
            sb.append("<目标>");
        } else {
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
        }
        if (extra != null && !extra.isBlank()) {
            sb.append(" <").append(extra).append(">");
        }
        return sb.toString();
    }

    /** 这个动作一共要几个词。物品+目标的动作共用第二个词。 */
    public int tokenCount() {
        int count = needsTarget ? 2 : 1;
        if (itemMode != ItemMode.NONE && !needsTarget) count++;
        if (extra != null && !extra.isBlank()) count++;
        return count;
    }
}
