package com.textrpg.game;

import com.textrpg.component.Entity;
import com.textrpg.component.Intent;
import com.textrpg.content.ContentLoader;
import com.textrpg.engine.Applicator;
import com.textrpg.engine.HandleResult;
import com.textrpg.rule.RuleEngine;
import com.textrpg.rule.RuleLoader;

import java.util.List;
import java.util.Scanner;

public class Game
{
    /** 初始世界内容的位置（classpath）。 */
    private static final String ENTITIES_RESOURCE = "/content/entities.yaml";
    /** 法则表的位置（classpath）。 */
    private static final String RULES_RESOURCE = "/rules/combat.yaml";

    public void run()
    {
        World world = new World();
        ContentLoader.loadEntities(world, ENTITIES_RESOURCE);

        // 玩家用原型识别，不用显示名：显示名是内容、可能被改；原型是结构
        Entity player = world.findByPrototype("player").stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("世界里没有 prototype=player 的实体"));

        // 法则来自数据，加一条规则不再需要改 Java
        RuleEngine engine = new RuleEngine(RuleLoader.load(RULES_RESOURCE));
        Applicator app = new Applicator(world);

        Scanner sc = new Scanner(System.in);
        System.out.println("可用命令: attack <目标名>");
        while (sc.hasNextLine()) {
            System.out.print("> ");
            String line = sc.nextLine().trim();
            if (line.equals("quit")) break;

            String[] parts = line.split("\\s+");
            if (parts.length != 2) {
                System.out.println("格式: attack <目标名>");
                continue;
            }

            // 目标从世界里查，不再有写死的 goblin 变量
            List<Entity> found = world.findByName(parts[1]);
            if (found.isEmpty()) {
                System.out.println("找不到目标: " + parts[1]);
                continue;
            }
            if (found.size() > 1) {
                System.out.println("有多样东西叫 " + parts[1] + "，请说得更具体");
                continue;
            }
            Entity target = found.get(0);

            // 玩家选择 item（这里没有，传 null），组成 Intent
            Intent intent = new Intent(player, null, parts[0], target);

            HandleResult result = engine.handle(world, intent);
            app.apply(result.changes());
            if (!result.isOk()) {
                System.out.println(result.message());
            }

            System.out.println(target.name() + " hp = " + target.attr("hp", 0.0));
        }
    }
}
