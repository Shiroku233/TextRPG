package com.textrpg.game;

import com.textrpg.component.Change;
import com.textrpg.component.Intent;
import com.textrpg.engine.Applicator;
import com.textrpg.engine.RuleEngine;
import com.textrpg.rule.RuleTable;

import java.util.List;
import java.util.Scanner;

public class Game
{
    public void run()
    {
        World world = new World();

        // 玩家
        Entity player = world.createEntity("玩家","player");
        player.setAttr("strength", 6);
        player.setAttr("hp", 20);

        // 哥布林
        Entity goblin = world.createEntity("哥布林","goblin");
        goblin.setAttr("hp", 10);
        goblin.setAttr("defense", 2);

        RuleEngine engine = new RuleEngine(RuleTable.build());
        Applicator app = new Applicator(world);

        Scanner sc = new Scanner(System.in);
        System.out.println("可用命令: attack <target>   (target: goblin)");
        while (sc.hasNextLine()) {
            System.out.print("> ");
            String line = sc.nextLine().trim();
            if (line.equals("quit")) break;

            String[] parts = line.split("\\s+");
            if (parts.length != 2) {
                System.out.println("格式: attack <target>");
                continue;
            }

            Entity target = switch (parts[1]) {
                case "goblin" -> goblin;
                default -> null;
            };
            if (target == null) {
                System.out.println("找不到目标: " + parts[1]);
                continue;
            }

            // 玩家选择 item（这里没有，传 null），组成 Intent
            Intent intent = new Intent(player, null, parts[0], target);

            List<Change> changes = engine.handle(world, intent);
            app.apply(changes);

            System.out.println("goblin hp = " + goblin.attr("hp", 0));
        }
    }
}
