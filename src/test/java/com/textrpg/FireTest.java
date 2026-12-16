package com.textrpg;

import com.textrpg.core.component.Entity;
import com.textrpg.app.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 火：火种条件、周期伤害、燃烧物投掷。
 */
class FireTest {

    private static Entity byName(Session session, String name) {
        return session.world().findByName(name).get(0);
    }

    @Test
    void cannotIgniteSomethingThatIsAlreadyBurning() {
        Session session = new Session();
        session.execute("ignite 木棍");

        // 点燃后名字变成"火把"，再点同一根就是"已经烧着了"
        assertEquals(List.of("[提示] 条件不满足"), session.execute("ignite 火把"));
    }

    @Test
    void burningDealsDamageEveryMinute() {
        Session session = new Session();
        Entity goblin = byName(session, "哥布林");
        session.world().setEntityAttr(goblin, "hp", 30.0);

        session.execute("ignite 木棍");
        session.execute("take 火把");
        session.execute("throw 火把 to 哥布林");

        assertTrue(goblin.hasAttr("burning"), "扔的是烧着的木棍，目标应当烧起来");
        double afterThrow = goblin.attr("hp", 0.0);

        session.execute("wait");   // 60 秒，正好一次周期

        assertEquals(afterThrow - 1.0, goblin.attr("hp", 0.0), 1e-9,
                "燃烧每 60 秒掉 1 点血");
    }

    @Test
    void burningStopsWhenTheStatusExpires() {
        Session session = new Session();
        Entity goblin = byName(session, "哥布林");
        session.world().setEntityAttr(goblin, "hp", 100.0);

        session.execute("ignite 木棍");
        session.execute("take 火把");
        session.execute("throw 火把 to 哥布林");

        // 600 秒燃烧 + 10 次周期；先跑完燃烧期，再确认不再掉血
        for (int i = 0; i < 12; i++) {
            session.execute("wait");
        }
        assertTrue(!goblin.hasAttr("burning"), "一小时后应当熄灭：" + goblin.attrs());

        double afterBurn = goblin.attr("hp", 0.0);
        session.execute("wait");
        assertEquals(afterBurn, goblin.attr("hp", 0.0), 1e-9, "熄灭后不再掉血");
    }

    @Test
    void burningTorchInHandCanIgniteWood() {
        Session session = new Session(false);
        session.execute("ignite 木棍");
        session.execute("take 火把");
        for (int i = 0; i < 3; i++) session.execute("move 南");

        List<String> lines = session.execute("ignite 木头");

        assertTrue(lines.stream().anyMatch(l -> l.contains("点着了")), lines.toString());
        assertTrue(byName(session, "柴火").hasAttr("burning"), "木头应该被点着");
    }

    @Test
    void burningTorchInBagCanIgniteWood() {
        Session session = new Session(false);
        session.execute("ignite 木棍");
        session.execute("take 火把");
        session.execute("stow 火把");
        for (int i = 0; i < 3; i++) session.execute("move 南");

        List<String> lines = session.execute("ignite 木头");

        assertTrue(lines.stream().anyMatch(l -> l.contains("点着了")),
                "背包里的火把也算火源：" + lines);
        assertTrue(byName(session, "柴火").hasAttr("burning"));
    }

    @Test
    void burnoutRestoresTheStickAndRemovesFirePower() {
        Session session = new Session();
        double mass = session.world().findByName("木棍").get(0).attr("mass", 0.0);

        session.execute("ignite 木棍");
        Entity torch = session.world().findByName("火把").get(0);
        assertEquals(1.0, torch.attr("fire_power", 0.0), 1e-9, "点着的木棍有火势 1");

        for (int i = 0; i < 12; i++) {
            session.execute("wait");
        }

        Entity stick = session.world().findByName("木棍").get(0);
        assertTrue(!stick.hasAttr("fire_power"), "烧完要去掉火势");
        assertTrue(!stick.hasAttr("original_name"), "临时字段也要清掉");
        assertEquals(mass - 0.05, stick.attr("mass", 0.0), 1e-9, "烧掉一截");
    }

    @Test
    void extinguishStopsThePeriodicDamage() {
        Session session = new Session();
        Entity goblin = byName(session, "哥布林");
        session.world().setEntityAttr(goblin, "hp", 30.0);

        session.execute("ignite 木棍");
        session.execute("take 火把");
        session.execute("throw 火把 to 哥布林");
        session.execute("extinguish 哥布林");

        double afterExtinguish = goblin.attr("hp", 0.0);
        session.execute("wait");

        assertEquals(afterExtinguish, goblin.attr("hp", 0.0), 1e-9);
    }
}
