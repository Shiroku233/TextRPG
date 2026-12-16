package com.textrpg.core.engine;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.content.catalog.LabelCatalog;
import com.textrpg.core.model.world.Stacks;

import java.util.ArrayList;
import java.util.List;

/**
 * 把变更渲染成人能读的**带类型标记**的一行。
 * <p>
 * 标记的用途是让玩家一眼分清"这是结果、这是提示、这是叙述"：
 * <ul>
 *   <li>{@code [变化]} —— 世界状态变了</li>
 *   <li>{@code [状态]} —— 限时状态的开始/结束</li>
 *   <li>{@code [叙述]} —— 规则的一句解释，不改变世界</li>
 * </ul>
 * 属性名走 {@link LabelCatalog}，避免输出里中英混搭。
 * <p>
 * 渲染发生在变更**已应用之后**，所以增量可以显示成"变化 → 结果"。
 */
public final class ChangeRenderer {

    public static final String TAG_CHANGE = "[变化]";
    public static final String TAG_STATUS = "[状态]";
    public static final String TAG_NARRATE = "[叙述]";

    private final LabelCatalog labels;

    public ChangeRenderer(LabelCatalog labels) {
        this.labels = labels;
    }

    public List<String> render(List<Change> changes) {
        List<String> lines = new ArrayList<>(changes.size());
        for (Change change : changes) {
            switch (change) {
                case Change.SetAttr c -> lines.add(TAG_CHANGE + " "
                        + label(c.target()) + " " + labels.attr(c.key())
                        + " = " + format(c.value()));

                case Change.AddAttr c -> lines.add(TAG_CHANGE + " "
                        + label(c.target()) + " " + labels.attr(c.key()) + " "
                        + signed(c.value()) + " → " + format(c.target().attr(c.key())));

                case Change.CreateEntity c -> lines.add(TAG_CHANGE + " "
                        + "创建了 " + c.name() + "（" + c.prototype() + "）");

                case Change.Move c -> lines.add(TAG_CHANGE + " "
                        + label(c.target()) + " → " + describe(c.destination(), c.cell()));

                case Change.SetName c -> lines.add(TAG_CHANGE + " "
                        + "改名为 " + c.baseName() + "#" + c.target().id());

                case Change.Narrate c -> lines.add(TAG_NARRATE + " " + c.text());

                case Change.StatusAdd c -> lines.add(TAG_STATUS + " "
                        + label(c.target()) + " " + labels.attr(c.status())
                        + (c.seconds() > 0
                        ? " = true（" + c.seconds() + " 秒后结束）"
                        : ""));

                case Change.StatusRemove c -> lines.add(TAG_STATUS + " "
                        + label(c.target()) + " " + labels.attr(c.status()) + " 结束");

                case Change.Destroy c -> lines.add(TAG_CHANGE + " "
                        + label(c.target()) + " 消失了");

                case Change.DestroyAndEject c -> lines.add(TAG_CHANGE + " "
                        + label(c.target()) + " 消失了");

                case Change.RemoveAttr c -> lines.add(TAG_CHANGE + " "
                        + label(c.target()) + " " + labels.attr(c.key()) + " 移除");
            }
        }
        return lines;
    }

    private static String label(Entity entity) {
        return entity == null ? "?" : Stacks.displayName(entity);
    }

    /** 目的地：空间名 +（如果有网格）格坐标。 */
    private static String describe(Entity destination, Cell cell) {
        if (destination == null) return "不在任何地方";
        if (cell == null) return destination.name();
        return destination.name() + " (" + cell.x() + "," + cell.y() + ")";
    }

    private static String signed(Object value) {
        if (value instanceof Number n) {
            double d = n.doubleValue();
            return (d >= 0 ? "+" : "") + numText(d);
        }
        return String.valueOf(value);
    }

    /** 把属性值渲染成人能读的文本。也供 {@code look} 与视窗复用。 */
    public static String format(Object value) {
        if (value instanceof Number n) {
            return numText(n.doubleValue());
        }
        return String.valueOf(value);
    }

    /**
     * 整数不带小数点：4.0 显示成 4。
     * <p>
     * 非整数保留两位小数再抹掉尾零：浮点运算会产生
     * {@code 2.4000000000000004} 这种噪声，显示层不该把它透给玩家。
     */
    private static String numText(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            return Double.toString(d);
        }
        double rounded = Math.round(d * 100.0) / 100.0;
        if (rounded == Math.rint(rounded)) {
            return Long.toString((long) rounded);
        }
        return java.math.BigDecimal.valueOf(rounded).stripTrailingZeros().toPlainString();
    }
}
