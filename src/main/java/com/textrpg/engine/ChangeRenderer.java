package com.textrpg.engine;

import com.textrpg.component.Cell;
import com.textrpg.component.Change;
import com.textrpg.component.Entity;

import java.util.ArrayList;
import java.util.List;

/**
 * 把变更渲染成人能读的一行文字。
 * <p>
 * 这是"通用输出"（清单 D-05）：之前控制台只打印目标 hp，
 * 导致 broken / burning / 新建实体这些效果全都看不见。
 * <p>
 * 渲染发生在变更<b>已应用之后</b>，所以增量可以显示成"变化 → 结果"。
 */
public final class ChangeRenderer {

    private ChangeRenderer() {}

    public static List<String> render(List<Change> changes) {
        List<String> lines = new ArrayList<>(changes.size());
        for (Change change : changes) {
            switch (change) {
                case Change.SetAttr c -> lines.add(
                        label(c.target()) + "." + c.key() + " = " + text(c.value()));

                case Change.AddAttr c -> lines.add(
                        label(c.target()) + "." + c.key() + " " + signed(c.value())
                                + " → " + text(c.target().attr(c.key())));

                case Change.CreateEntity c -> lines.add(
                        "创建了 " + c.name() + "（" + c.prototype() + "）");

                case Change.Move c -> lines.add(
                        label(c.target()) + " → " + describe(c.destination(), c.cell()));

                case Change.SetName c -> lines.add(
                        "改名为 " + c.baseName() + "#" + c.target().id());

                case Change.Narrate c -> lines.add(c.text());

                case Change.StatusAdd c -> lines.add(
                        label(c.target()) + "." + c.status() + " = true（" + c.seconds() + " 秒后结束）");

                case Change.StatusRemove c -> lines.add(
                        label(c.target()) + "." + c.status() + " 结束");

                case Change.Destroy c -> lines.add(label(c.target()) + " 消失了");
            }
        }
        return lines;
    }

    private static String label(Entity entity) {
        return entity == null ? "?" : entity.name();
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

    private static String text(Object value) {
        return format(value);
    }

    /** 把属性值渲染成人能读的文本。也供 {@code look} 复用。 */
    public static String format(Object value) {
        if (value instanceof Number n) {
            return numText(n.doubleValue());
        }
        return String.valueOf(value);
    }

    /** 整数不带小数点：4.0 显示成 4。 */
    private static String numText(double d) {
        if (d == Math.rint(d) && !Double.isInfinite(d)) {
            return Long.toString((long) d);
        }
        return Double.toString(d);
    }
}
