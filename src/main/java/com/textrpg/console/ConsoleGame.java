package com.textrpg.console;

import com.textrpg.app.Session;

import java.util.Scanner;

/**
 * 控制台适配器。
 * <p>
 * 它只做三件事：读一行、判断退出、把 {@link Session#execute(String)} 返回的行打出来。
 * 所有命令语义都在 {@link Session} 里，Web 壳复用同一份。
 */
public class ConsoleGame
{
    public void run()
    {
        Session session = new Session(true);

        Scanner sc = new Scanner(System.in);
        System.out.println(session.help());
        while (sc.hasNextLine()) {
            System.out.print("> ");
            String line = sc.nextLine().trim();
            if (line.equals("quit")) break;

            for (String out : session.execute(line)) {
                System.out.println(out);
            }
            for (Session.GoalState goal : session.drainNewlyCompletedGoals()) {
                System.out.println("[事件] 里程碑达成：" + goal.title());
            }
        }
    }
}
