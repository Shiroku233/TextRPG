package com.textrpg;

import com.textrpg.core.component.Entity;
import com.textrpg.app.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 会话层：命令语义的唯一实现。
 * <p>
 * 这些测试不经过控制台，直接验证 {@code execute} 返回的文本行 ——
 * 以后 Web 壳调用的是同一个方法，所以它测的正是网页会看到的内容。
 */
class SessionTest {

    @Test
    void cannotDropWhatYouAreNotHolding() {
        Session session = new Session();
        Entity knife = session.world().findByName("匕首").get(0);
        com.textrpg.core.component.Cell before =
                session.world().cellOf(knife).orElseThrow();

        session.execute("drop 匕首");

        assertEquals(before, session.world().cellOf(knife).orElseThrow(),
                "没拿在手上的东西不该被 drop 拉到脚下");
    }

    @Test
    void canTakeItemsOutOfAHeldChest() {
        Session session = new Session();
        com.textrpg.core.model.world.World world = session.world();
        com.textrpg.core.component.Entity space =
                world.locationOf(session.player()).orElseThrow();
        world.move(session.player(), space, new com.textrpg.core.component.Cell(4, 10));

        Entity chest = world.findByName("木箱").get(0);
        session.execute("take 木箱");

        Entity appleStack = world.contents(chest).stream()
                .filter(com.textrpg.core.model.world.Stacks::isStack)
                .findFirst().orElseThrow();
        List<String> lines = session.execute("take " + appleStack.name());

        assertEquals(com.textrpg.core.model.world.Containers.handOf(world, session.player()),
                world.parentOf(appleStack).orElse(null),
                "抱着箱子也要能拿出里面的苹果堆：" + lines);
    }

    @Test
    void attackShowsDeltaAndResult() {
        List<String> lines = new Session().execute("attack 哥布林");

        assertEquals(1, lines.size(), lines.toString());
        // 形如 "[变化] 哥布林#3 生命 -4 → 6"
        assertTrue(lines.get(0).contains("哥布林#"), lines.toString());
        assertTrue(lines.get(0).contains("生命"), lines.toString());
        assertTrue(lines.get(0).endsWith("→ 6"), lines.toString());
    }

    @Test
    void breakShowsCreationAndBothAttrs() {
        List<String> lines = new Session().execute("break 木棍");

        assertEquals(3, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("创建了 断木棍"), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("质量 = 0.15")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("已折断 = true")), lines.toString());
    }

    @Test
    void unknownTargetIsReportedAsText() {
        assertEquals(List.of("[提示] 找不到目标: 恐龙"), new Session().execute("attack 恐龙"));
    }

    @Test
    void unknownActionListsAvailableOnes() {
        List<String> lines = new Session().execute("dance 哥布林");

        assertTrue(lines.get(0).contains("未知动作"), lines.toString());
        assertTrue(lines.get(0).contains("attack"), lines.toString());
    }

    @Test
    void wrongArityShowsUsageFromCatalog() {
        assertEquals(List.of("[提示] 用法: attack <creature> [with <item>]"), new Session().execute("attack"));
    }

    @Test
    void sharpWeaponAddsEdgeDamage() {
        Session session = new Session();
        session.execute("take 匕首");

        // 徒手 6；持匕首：base 4 + edge 2，中间一行解释"为什么更疼"
        List<String> lines = session.execute("attack 哥布林 with 匕首");

        assertEquals(3, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("哥布林#"), lines.toString());
        assertTrue(lines.get(0).endsWith("-4 → 6"), lines.toString());
        assertEquals("[叙述] 锋利加成", lines.get(1), "锋利加成应当自成一解释行");
        assertTrue(lines.get(2).endsWith("-2 → 4"), lines.toString());
    }

    @Test
    void dullWeaponDoesNotAddEdgeDamage() {
        Session session = new Session();
        session.execute("take 木棍");

        // 木棍 sharpness=0，不产生 EDGE，等同徒手，也没有解释行
        List<String> lines = session.execute("attack 哥布林 with 木棍");

        assertEquals(1, lines.size(), "不该有锋利加成行：" + lines);
        assertTrue(lines.get(0).endsWith("→ 6"), lines.toString());
    }

    @Test
    void weaponMustBeInHand() {
        Session session = new Session();
        Entity dagger = session.world().findByName("匕首").get(0);

        assertEquals(List.of("[提示] 条件不满足"),
                session.execute("attack 哥布林 with 匕首"));
    }

    @Test
    void weaponInsideTheBagDoesNotCount() {
        Session session = new Session();
        session.execute("take 匕首");
        session.execute("stow 匕首");

        List<String> lines = session.execute("attack 哥布林 with 匕首");

        assertTrue(lines.get(0).contains("条件不满足"), lines.toString());
    }

    @Test
    void renameWithoutNewNameShowsUsage() {
        assertEquals(List.of("[提示] 动作 rename 缺少 to；用法: rename <entity> to <text>"),
                new Session().execute("rename 木棍"));
    }

    // ---------------- 时间 ----------------

    @Test
    void actionAdvancesTime() {
        Session session = new Session();
        session.execute("attack 哥布林");

        assertEquals(5, session.world().now());
    }

    @Test
    void lookIsFree() {
        Session session = new Session();
        session.execute("look");
        session.execute("look 木棍");

        assertEquals(0, session.world().now());
    }

    @Test
    void failedCommandDoesNotAdvanceTime() {
        Session session = new Session();
        session.execute("attack 恐龙");
        session.execute("dance 哥布林");

        assertEquals(0, session.world().now());
    }

    @Test
    void burningGetsADeadline() {
        Session session = new Session();
        session.execute("ignite 木棍");
        Entity stick = session.world().findByName("火把").get(0);

        assertEquals(Boolean.TRUE, stick.attr("burning"));
        // 时间戳在本条命令开始时取，所以是 0 + 600
        assertEquals(600.0, stick.attr("burning_until", 0.0), 1e-9);
        assertEquals(5, session.world().now(), "点燃本身花 5 秒");
    }

    @Test
    void burningExpiresAfterWaiting() {
        Session session = new Session();
        session.execute("ignite 木棍");
        Entity stick = session.world().findByName("火把").get(0);

        List<String> last = List.of();
        for (int i = 0; i < 10; i++) {
            last = session.execute("wait");
        }

        assertNull(stick.attr("burning"), "600 秒后应当熄灭：" + last);
        assertNull(stick.attr("burning_until"), "到期时间也要一起清掉");
        assertTrue(last.stream().anyMatch(l -> l.contains("熄灭了")), last.toString());
    }

    @Test
    void extinguishRemovesItImmediately() {
        Session session = new Session();
        session.execute("ignite 木棍");
        Entity stick = session.world().findByName("火把").get(0);

        session.execute("extinguish 火把");

        assertNull(stick.attr("burning"));
        assertNull(stick.attr("burning_until"));
    }

    @Test
    void lookShowsStatusButHidesInternalDeadline() {
        Session session = new Session();
        session.execute("ignite 木棍");

        List<String> lines = session.execute("look 火把");

        assertTrue(lines.stream().anyMatch(l -> l.contains("状态: 燃烧")), lines.toString());
        assertTrue(lines.stream().noneMatch(l -> l.contains("_until")), lines.toString());
    }

    @Test
    void missingItemIsReported() {
        assertEquals(List.of("[提示] 找不到物品: 不存在"), new Session().execute("attack 哥布林 with 不存在"));
    }

    @Test
    void distantEnemyCannotBeAttacked() {
        // 史莱姆在 (6,6)，玩家在 (3,4)，距离 3
        List<String> lines = new Session().execute("attack 史莱姆");

        assertEquals(List.of("[提示] 条件不满足"), lines);
    }

    @Test
    void lookSeparatesNearAndFar() {
        List<String> lines = new Session().execute("look");

        assertTrue(lines.stream().anyMatch(l -> l.startsWith("附近:") && l.contains("哥布林")),
                lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.startsWith("远处:") && l.contains("史莱姆")),
                lines.toString());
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
        assertTrue(lines.stream().anyMatch(l -> l.contains("质量 = 0.3")), lines.toString());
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
    void stowMovesCarriedItemToBag() {
        Session session = new Session();
        session.execute("take 木棍");
        session.execute("stow 木棍");

        Entity stick = session.world().findByName("木棍").get(0);
        Entity bag = session.world().findByName("背包").get(0);

        assertEquals(bag, session.world().parentOf(stick).orElseThrow(),
                "收进背包 = 变成背包实体的子实体");
    }

    @Test
    void holdBringsItemBackToHand() {
        Session session = new Session();
        session.execute("take 木棍");
        session.execute("stow 木棍");
        session.execute("hold 木棍");

        Entity stick = session.world().findByName("木棍").get(0);
        assertEquals(com.textrpg.core.model.world.Containers.handOf(
                        session.world(), session.player()),
                session.world().parentOf(stick).orElse(null),
                "拿回手上 = 回到手部本体容器");
    }

    @Test
    void stowRequiresHoldingTheItem() {
        // 木棍还在地上，不在身上
        assertEquals(List.of("[提示] 条件不满足"), new Session().execute("stow 木棍"));
    }

    @Test
    void duplicatesCanBeTargetedById() {
        Session session = new Session();
        session.execute("break 木棍");
        session.execute("break 木棍");

        List<Entity> halves = session.world().findByName("断木棍");
        assertEquals(2, halves.size(), "折两次应当有两段");

        Entity chosen = halves.get(0);
        List<String> lines = session.execute("ignite " + chosen.name());

        assertTrue(lines.stream().anyMatch(l -> l.contains("燃烧 = true")), lines.toString());
        assertEquals(Boolean.TRUE, chosen.attr("burning"));
        assertNull(halves.get(1).attr("burning"), "另一段不该被点着");
    }

    @Test
    void ambiguousBaseNameIsReported() {
        Session session = new Session();
        session.execute("break 木棍");
        session.execute("break 木棍");

        assertEquals(List.of("[提示] 有多样东西叫 断木棍，请说得更具体"),
                session.execute("ignite 断木棍"));
    }

    @Test
    void renameChangesDisplayNameButKeepsIdentity() {
        Session session = new Session();
        Entity stick = session.world().findByName("木棍").get(0);

        List<String> lines = session.execute("rename 木棍 to 老伙计");

        assertTrue(lines.get(0).contains("改名为"), lines.toString());
        assertEquals("老伙计#" + stick.id(), stick.name());
    }

    @Test
    void brokenHalfAppearsWhereTheOriginalWas() {        Session session = new Session();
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

        assertTrue(lines.stream().anyMatch(l -> l.contains("燃烧 = true"))
                        && lines.stream().anyMatch(l -> l.contains("改名为 火把#")),
                "断木棍应当继承原木棍的燃点，从而可以被点燃并改名火把：" + lines);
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
