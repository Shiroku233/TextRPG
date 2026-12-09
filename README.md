# TextRPG

一个以"世界法则"驱动的文字 RPG。玩家是世界里一个普通实体，能做什么由属性、能力与法则实时推导；开发者产出的是法则与材料，不是任务与对白。

## 怎么跑

需要 JDK 21。用项目自带的 Maven Wrapper：

```powershell
.\mvnw.cmd test        # 跑测试
.\mvnw.cmd compile     # 只编译
```

**控制台版**：运行 `com.textrpg.Main`（IDEA 里右键 Run）。

**网页版**：运行 `com.textrpg.web.WebMain`，控制台会打印地址：

```
TextRPG web: http://localhost:8080
```

浏览器打开即可。端口可以传参覆盖，传 `0` 让系统自动分配：

```
com.textrpg.web.WebMain 8081
```

## 现在能做什么

```
look                # 你在哪、附近有什么、身上有什么
look 木棍           # 看某个东西的属性
attack 哥布林       # 10 - max(0, 力量6 - 防御2) = 6
attack 匕首 哥布林   # 持械：基础伤害 + 锋利加成
break 木棍          # 折断，产生"断木棍"，质量守恒
ignite 木棍         # 点燃（目前只置 burning 标记）
take 木棍           # 拿在身上
drop 木棍           # 放回所在空间
```

网页版还支持重置世界（按钮）。

## 目录

```
src/main/java/com/textrpg/
├─ component/    实体、意图、变更、效果（数据载体）
├─ capability/   能力与"按实体分组的能力快照"
├─ expr/         规则语言的表达式：AST、解析、求值
├─ rule/         法则：Rule / EffectSpec / RuleLoader / RuleEngine
├─ engine/       管线：能力推导、条件判定、效果展开、变更应用
├─ content/      YAML 装载：实体、异常、共用 mapper
├─ game/         World / Session / 控制台适配器
└─ web/          最简 Web 壳（JDK 自带 HttpServer）
```

数据文件：

```
src/main/resources/
├─ content/entities.yaml   初始世界
└─ rules/combat.yaml       战斗与物品法则
```

## 改内容不用改代码

- **加实体**：往 `entities.yaml` 追加一条
- **加法则**：往 `combat.yaml` 追加一条（`when` 是表达式，`effects` 里的字符串以 `=` 开头才是表达式）
- **加新动词**：写一条 `action: 新动词` 的规则，直接输入即可

写完重启进程（规则在启动时一次性加载）。

## 文档

`docs/` 是本地的设计文档仓库（不随主仓库推送）：

| 文档 | 内容 |
|---|---|
| 01-想法策划 | 设计意图与边界 |
| 02-架构设计 | 目标架构 |
| 04-完备性判据 | 什么问题才有资格改框架 |
| 05-普通问题修改清单 | 待办与已完成 |
| 09-规则语言规范 | **规则语言的权威定义** |
| 10-世界与交互提案 | 空间/时间/身份的设计 |

## 当前边界

- **位置**：只有"属于哪个空间"的包含关系，没有坐标、没有距离
- **时间**：没有推进、没有状态时长（`burning` 只是个标记）
- **容器**：人身上不区分"手"和"背包"，拿起就是挂在身上
- 单会话、内存态：重启即重置
