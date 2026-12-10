package com.textrpg.core.engine;

import com.textrpg.core.component.Change;

import java.util.List;

/**
 * 一次 Intent 的处理结果：把"状态 + 消息 + 变更"一起交给调用方。
 * <p>
 * 引擎只负责判断发生了什么、为什么，不负责呈现。
 * 控制台、Web、日志各自决定怎么使用 message 和 changes。
 */
public record HandleResult(Status status, String message, List<Change> changes) {

    public enum Status {
        /** 至少有一条规则命中并产出了变更 */
        OK,
        /** 没有任何规则能处理这个动作 */
        UNKNOWN_ACTION,
        /** 有规则，但条件都不满足 */
        NO_CONDITION
    }

    public HandleResult {
        changes = List.copyOf(changes);
    }

    public static HandleResult ok(List<Change> changes) {
        return new HandleResult(Status.OK, "", changes);
    }

    public static HandleResult unknownAction(String action) {
        return new HandleResult(Status.UNKNOWN_ACTION, "Action无法理解: " + action, List.of());
    }

    public static HandleResult noCondition() {
        return new HandleResult(Status.NO_CONDITION, "条件不满足", List.of());
    }

    public boolean isOk() {
        return status == Status.OK;
    }
}
