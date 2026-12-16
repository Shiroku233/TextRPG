package com.textrpg;

import com.textrpg.core.content.catalog.ActionCatalog;
import com.textrpg.core.model.action.ActionDef;
import com.textrpg.core.model.action.IntentParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 通用意图语法：一个句式，动作表只负责语义签名。
 */
class IntentSyntaxTest {

    private static final ActionCatalog ACTIONS =
            ActionCatalog.load("/content/template/actions.yaml");

    private static IntentParser.Parsed parse(String line) throws Exception {
        return IntentParser.parse(ACTIONS, line, false);
    }

    @Test
    void rolesCanAppearInAnyOrderAndQuantityStaysOnTheme() throws Exception {
        IntentParser.Parsed parsed = parse("put to 木箱 木棍 2");

        assertEquals("put", parsed.action().key());
        assertEquals("木棍", parsed.theme().raw());
        assertEquals("木箱", parsed.roles().get("to").raw());
        assertEquals("2", parsed.quantity().raw());
    }

    @Test
    void themeCanComeBeforeRole() throws Exception {
        IntentParser.Parsed parsed = parse("take 木棍 2 from 木箱");

        assertEquals("木棍", parsed.theme().raw());
        assertEquals("2", parsed.quantity().raw());
        assertEquals("木箱", parsed.roles().get("from").raw());
    }

    @Test
    void actionSignatureRejectsUnsupportedRole() {
        IntentParser.CommandSyntaxException ex = assertThrows(
                IntentParser.CommandSyntaxException.class,
                () -> parse("look with 木棍"));
        assertTrue(ex.getMessage().contains("不接受角色"), ex.getMessage());
    }

    @Test
    void actionSignatureRejectsUnsupportedQuantity() {
        IntentParser.CommandSyntaxException ex = assertThrows(
                IntentParser.CommandSyntaxException.class,
                () -> parse("attack 哥布林 2"));
        assertTrue(ex.getMessage().contains("不接受数量"), ex.getMessage());
    }

    @Test
    void requiredRoleMissingShowsUsage() {
        IntentParser.CommandSyntaxException ex = assertThrows(
                IntentParser.CommandSyntaxException.class,
                () -> parse("put 木棍 2"));
        assertTrue(ex.getMessage().contains("put <item> to <container> [quantity]"), ex.getMessage());
    }

    @Test
    void duplicateRoleIsRejected() {
        IntentParser.CommandSyntaxException ex = assertThrows(
                IntentParser.CommandSyntaxException.class,
                () -> parse("take 木棍 from 木箱 from 背包"));
        assertTrue(ex.getMessage().contains("重复"), ex.getMessage());
    }

    @Test
    void variablesAreAllowedOnlyInTemplates() throws Exception {
        IntentParser.Parsed template = IntentParser.parse(ACTIONS,
                "take $item $count from $box", true);
        assertEquals("item", template.theme().raw());
        assertTrue(template.theme().variable());
        assertTrue(template.quantity().variable());

        IntentParser.CommandSyntaxException ex = assertThrows(
                IntentParser.CommandSyntaxException.class,
                () -> parse("take $item"));
        assertTrue(ex.getMessage().contains("不能使用变量"), ex.getMessage());
    }

    @Test
    void unknownActionListsCatalogKeys() {
        IntentParser.CommandSyntaxException ex = assertThrows(
                IntentParser.CommandSyntaxException.class,
                () -> parse("dance 哥布林"));
        assertTrue(ex.getMessage().contains("未知动作"), ex.getMessage());
        assertTrue(ex.getMessage().contains("attack"), ex.getMessage());
    }

    @Test
    void quotedTextIsAcceptedForTextSlot() throws Exception {
        IntentParser.Parsed parsed = parse("rename 木棍 to \"Old Stick\"");
        assertEquals("木棍", parsed.theme().raw());
        assertEquals("Old Stick", parsed.roles().get("to").raw());
        assertTrue(parsed.roles().get("to").quoted());
        assertEquals(ActionDef.ValueType.TEXT, parsed.action().role("to").type());
    }

    @Test
    void usageComesFromSemanticSignature() {
        ActionDef attack = ACTIONS.find("attack").orElseThrow();
        ActionDef put = ACTIONS.find("put").orElseThrow();

        assertEquals("attack <creature> [with <item>]", attack.usage());
        assertEquals("put <item> to <container> [quantity]", put.usage());
        assertFalse(attack.usage().contains("物品-"));
    }
}
