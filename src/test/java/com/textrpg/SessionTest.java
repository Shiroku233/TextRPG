package com.textrpg;

import com.textrpg.game.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 会话层：命令语义的唯一实现。
 * <p>
 * 这些测试不经过控制台，直接验证 {@code execute} 返回的文本行 ——
 * 以后 Web 壳调用的是同一个方法，所以它测的正是网页会看到的内容。
 */
class SessionTest {

    @Test
    void attackShowsDeltaAndResult() {
        List<String> lines = new Session().execute("attack 哥布林");

        assertEquals(1, lines.size(), lines.toString());
        // 形如 "哥布林.hp -4 → 6"（6 是力量，2 是防御）
        assertTrue(lines.get(0).contains("哥布林.hp"), lines.toString());
        assertTrue(lines.get(0).contains("→"), lines.toString());
        assertTrue(lines.get(0).endsWith("6"), lines.toString());
    }

    @Test
    void breakShowsCreationAndBothAttrs() {
        List<String> lines = new Session().execute("break 木棍");

        assertEquals(3, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("创建了 断木棍"), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("木棍.mass = 0.15")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("木棍.broken = true")), lines.toString());
    }

    @Test
    void unknownTargetIsReportedAsText() {
        assertEquals(List.of("找不到目标: 石头"), new Session().execute("attack 石头"));
    }

    @Test
    void unknownActionListsAvailableOnes() {
        List<String> lines = new Session().execute("dance 哥布林");

        assertTrue(lines.get(0).contains("未知动作"), lines.toString());
        assertTrue(lines.get(0).contains("attack"), lines.toString());
    }

    @Test
    void wrongArityShowsUsageFromCatalog() {
        assertEquals(List.of("用法: attack [物品] <目标>"), new Session().execute("attack"));
    }

    @Test
    void sharpWeaponAddsEdgeDamage() {
        // 徒手：10 - max(0, 6-2) = 6
        // 持匕首：base 4 + edge(5*0.8*0.5=2)，逐条显示
        List<String> lines = new Session().execute("attack 匕首 哥布林");

        assertEquals(2, lines.size(), lines.toString());
        assertEquals("哥布林.hp -4 → 6", lines.get(0));
        assertEquals("哥布林.hp -2 → 4", lines.get(1));
    }

    @Test
    void dullWeaponDoesNotAddEdgeDamage() {
        // 木棍 sharpness=0，不产生 EDGE，等同于徒手
        List<String> lines = new Session().execute("attack 木棍 哥布林");

        assertTrue(lines.get(0).endsWith("6"), lines.toString());
    }

    @Test
    void missingItemIsReported() {
        assertEquals(List.of("找不到物品: 不存在"), new Session().execute("attack 不存在 哥布林"));
    }

    @Test
    void lookShowsRoomAndEverythingAround() {
        List<String> lines = new Session().execute("look");

        assertTrue(lines.get(0).contains("空地"), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.startsWith("附近:") && l.contains("哥布林")),
                lines.toString());
    }

    @Test
    void lookAtEntityShowsItsAttrs() {
        List<String> lines = new Session().execute("look 木棍");

        assertTrue(lines.get(0).contains("木棍"), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("mass = 0.3")), lines.toString());
    }

    @Test
    void takeMovesItemOntoThePlayer() {
        Session session = new Session();
        session.execute("take 木棍");

        List<String> lines = session.execute("look");

        assertTrue(lines.stream().anyMatch(l -> l.startsWith("身上:") && l.contains("木棍")),
                lines.toString());
        assertTrue(lines.stream().noneMatch(l -> l.startsWith("附近:") && l.contains("木棍")),
                "拿起来之后就不在附近了：" + lines);
    }

    @Test
    void dropPutsItemBackIntoTheRoom() {
        Session session = new Session();
        session.execute("take 木棍");
        session.execute("drop 木棍");

        List<String> lines = session.execute("look");

        assertTrue(lines.stream().anyMatch(l -> l.startsWith("附近:") && l.contains("木棍")),
                lines.toString());
        assertTrue(lines.stream().noneMatch(l -> l.startsWith("身上:")), lines.toString());
    }

    @Test
    void brokenHalfAppearsWhereTheOriginalWas() {
        Session session = new Session();
        session.execute("break 木棍");

        List<String> lines = session.execute("look");

        assertTrue(lines.stream().anyMatch(l -> l.startsWith("附近:") && l.contains("断木棍")),
                "新实体应当落在原木棍所在的空间：" + lines);
    }

    @Test
    void blankInputProducesNothing() {
        assertTrue(new Session().execute("   ").isEmpty());
    }

    @Test
    void brokenHalfCanBeIgnited() {
        Session session = new Session();
        session.execute("break 木棍");

        List<String> lines = session.execute("ignite 断木棍");

        assertTrue(lines.stream().anyMatch(l -> l.contains("断木棍.burning = true")),
                "断木棍应当继承原木棍的燃点，从而可以被点燃：" + lines);
    }

    @Test
    void resetRestoresTheWorld() {
        Session session = new Session();
        session.execute("attack 哥布林");
        session.execute("attack 哥布林");   // hp 会变成 -2

        session.reset();

        List<String> lines = session.execute("attack 哥布林");
        assertTrue(lines.get(0).endsWith("6"),
                "重置后哥布林应当满血 10，再挨一击回到 6：" + lines);
    }
}
