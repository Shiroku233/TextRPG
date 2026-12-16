package com.textrpg;

import com.textrpg.core.content.catalog.ActionCatalog;
import com.textrpg.core.model.action.ActionDef;
import com.textrpg.core.content.base.ContentException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 动作词表：输入合法性元数据的来源。
 */
class ActionCatalogTest {

    private static ActionCatalog catalog() {
        return ActionCatalog.load("/content/template/actions.yaml");
    }

    @Test
    void loadsKnownActions() {
        ActionCatalog catalog = catalog();

        assertTrue(catalog.find("attack").isPresent());
        assertTrue(catalog.find("break").isPresent());
        assertTrue(catalog.find("ignite").isPresent());
        assertFalse(catalog.find("dance").isPresent());
    }

    @Test
    void usageIsGeneratedFromMetadata() {
        ActionDef attack = catalog().find("attack").orElseThrow();
        ActionDef breakStick = catalog().find("break").orElseThrow();

        assertEquals("attack <creature> [with <item>]", attack.usage(), "attack 的物品是可选的");
        assertEquals("break <item>", breakStick.usage(), "break 只需要主题物品");
        assertEquals("攻击", attack.label());
    }

    @Test
    void helpListsEveryAction() {
        String help = catalog().help();

        assertTrue(help.contains("attack <creature> [with <item>]"), help);
        assertTrue(help.contains("break <item>"), help);
        assertTrue(help.contains("ignite <entity>"), help);
    }

    @Test
    void unknownActionInRulesIsRejectedAtStartup() {
        // 词表与规则必须一致，否则玩家会看到"这个动词没反应"
        org.junit.jupiter.api.Assertions.assertThrows(
                ContentException.class,
                () -> catalog().requireKnown(java.util.List.of("attack", "dance")));
    }

    @Test
    void actionsCarryTimeCost() {
        ActionCatalog catalog = catalog();

        assertEquals(5, catalog.find("attack").orElseThrow().cost());
        assertEquals(60, catalog.find("wait").orElseThrow().cost(), "等待是 1 分钟");
        assertEquals(0, catalog.find("look").orElseThrow().cost(), "看一眼不花时间");
    }
}
