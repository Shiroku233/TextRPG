package com.textrpg.core.content.catalog;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.expr.Expr;
import com.textrpg.core.expr.ExprException;
import com.textrpg.core.expr.ExprParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 里程碑表：一局游戏里的引导目标。
 * <p>
 * 状态不放在这里：完成标记写在玩家身上（{@code goal_<id> = true}），
 * 这样自动进存档，读档/重置也不需要额外逻辑。
 */
public final class GoalCatalog {

    private static final TypeReference<List<RawGoal>> LIST = new TypeReference<>() {};

    /**
     * 一条里程碑。
     *
     * @param id    稳定标识，只能用小写字母/数字/下划线；也是完成属性的后缀
     * @param title 标题
     * @param hint  提示（可选）
     * @param when  完成条件；{@code $actor} = 玩家
     */
    public record Goal(String id, String title, String hint, Expr when) {}

    private final List<Goal> goals;

    private GoalCatalog(List<Goal> goals) {
        this.goals = List.copyOf(goals);
    }

    public List<Goal> all() {
        return goals;
    }

    public boolean isEmpty() {
        return goals.isEmpty();
    }

    public static GoalCatalog empty() {
        return new GoalCatalog(List.of());
    }

    public static GoalCatalog load(String resource) {
        try (InputStream in = GoalCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return fromRaws(resource, Yaml.MAPPER.readValue(in, LIST));
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static GoalCatalog fromRaws(String resource, List<RawGoal> raws) {
        if (raws == null) {
            return new GoalCatalog(List.of());
        }

        List<Goal> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        for (int i = 0; i < raws.size(); i++) {
            RawGoal raw = raws.get(i);
            if (raw == null || raw.id() == null || raw.id().isBlank()) {
                throw new ContentException(resource, 0, "第 " + (i + 1) + " 条里程碑缺少 id");
            }
            if (!raw.id().matches("[a-z0-9_]+")) {
                throw new ContentException(resource, 0,
                        "里程碑 id 只能用小写字母/数字/下划线: " + raw.id());
            }
            if (!seen.add(raw.id())) {
                throw new ContentException(resource, 0, "里程碑重复定义: " + raw.id());
            }
            if (raw.title() == null || raw.title().isBlank()) {
                throw new ContentException(resource, 0,
                        "里程碑 " + raw.id() + " 缺少 title");
            }
            if (raw.when() == null || raw.when().isBlank()) {
                throw new ContentException(resource, 0,
                        "里程碑 " + raw.id() + " 缺少 when");
            }

            Expr when;
            try {
                when = ExprParser.parse(raw.when());
            } catch (ExprException ex) {
                throw new ContentException(resource, 0,
                        "里程碑 " + raw.id() + " 的 when 表达式错误: " + ex.getMessage(), ex);
            }

            out.add(new Goal(raw.id(), raw.title(),
                    raw.hint() == null ? "" : raw.hint(), when));
        }
        return new GoalCatalog(out);
    }

    private record RawGoal(String id, String title, String hint,
                           @JsonProperty("when") String when) {}
}
