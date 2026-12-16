# TextRPG

一个以"世界法则"驱动的文字 RPG。玩家是世界里一个普通实体，能做什么由属性、能力与法则实时推导；开发者产出的是法则与材料，不是任务与对白。

## 怎么跑

### 发布版

需要 **Java 21**。用项目自带的 Maven Wrapper 构建可执行 jar：

```powershell
.\mvnw.cmd clean package
```

产物是 `target\TextRPG-0.1.0.jar`（已包含全部依赖）。分发时把 jar 和 `start.bat`、`start.sh`、`README.md`、`LICENSE`、`THIRD-PARTY-NOTICES.txt` 放在同一个目录即可。

```powershell
.\start.bat              # Windows；或直接双击
sh start.sh             # Linux / macOS（需要时先 chmod +x start.sh）
java -jar target\TextRPG-0.1.0.jar
```

- 默认端口 `8080`；不带参数启动且 8080 被占用时，会自动换一个空闲端口；
- 启动后自动打开浏览器（加 `-Dtextrpg.noBrowser=true` 或环境变量 `TEXTRPG_NO_BROWSER=1` 可关闭）；
- 手动指定端口：`java -jar target\TextRPG-0.1.0.jar 8081`；传 `0` 让系统分配；
- 启动会打印版本、实际地址和存档路径：
  ```
  TextRPG 0.1.0 web: http://localhost:8080
  存档: ...\saves\slot1.json
  ```

### 开发版

```powershell
.\mvnw.cmd test        # 跑测试
.\mvnw.cmd compile     # 只编译
```

**控制台版**：运行 `com.textrpg.Main`（IDEA 里右键 Run）。

**网页版**：运行 `com.textrpg.web.WebMain`，控制台会打印地址。

## 存档与重置

- 存档位置：**运行目录下的 `saves/slot1.json`**；
- **第一次运行会自动创建 `saves/` 目录**；
- `start.bat` / `start.sh` 会先切到自己所在目录，所以在源码树里运行和双击发布包时，存档都在 jar 旁边的 `saves/` 里；
- 网页的"保存 / 读取"按钮操作这个文件；每次命令请求后也会自动保存；
- 可以用 `-Dtextrpg.save=<路径>` 覆盖存档位置；
- 上一版放在用户目录 `~/.textrpg/saves/slot1.json` 的存档：如果运行目录还没有存档，首次启动时会自动复制回来（旧文件保留）；
- 存档只保存世界运行时状态，模板与规则在读档时重新加载；只有一个存档位。

**重置保护**：

- 网页上点"重置"会先弹出确认框；
- 服务端在重置前把当前存档备份为 `slot1.bak.json`（与 `slot1.json` 同目录）；备份失败就取消重置；
- 重置后立即把新世界保存到 `slot1.json`，所以"读取"拿到的是新开局；要找回旧档，手动把 `slot1.bak.json` 改回 `slot1.json` 即可；
- 里程碑也会随重置清空。

## 里程碑

网页右侧边缘有"里程碑"标签，点开是侧面抽屉。6 个引导目标：

1. 身上有东西
2. 生一堆火
3. 钓到一条鱼
4. 吃上烤鱼
5. 砍倒一棵树
6. 甩掉一只狼

达成后永久打勾（记在角色身上，随存档保存），并在命令结果里显示 `[事件] 里程碑达成：标题`。
定义在 `src/main/resources/content/template/goals.yaml`。

## 现在能做什么

### 输入规则

统一句式：

```text
动作 [主题] [from 来源] [to 目标/容器] [with 工具] [数量]
```

- 角色短语可以任意排序；主题最多一个；数量紧跟在主题后；
- 动作只声明语义签名，不再有 `物品-目标` 或各动作专属的拼写；
- 目标必须具体；重名时用 `look` 看到的 `名字#编号`，或写 `from` 指定来源容器；
- 有数量限制的动作：`take` / `drop` / `bag` / `stow` / `hold` / `put` / `place` 可选数量（省略表示整堆）；
  `split` 必填数量；`eat` / `cook` / `throw` / `ignite` / `extinguish` / `break` / `smash` 一次只处理 1 件，不接受数量；
- 物品动作的“在手上”约束由规则检查；`equip` / `unequip` 把背包等可装备物品在背上和手上切换；`loot` 搜刮可搜刮容器；
- 名字里不能有空格、`#`、`-`；角色词 `from` / `to` / `with` 作为基础名冲突时用 `名字#编号`；
- 方向：`北 / 南 / 东 / 西 / 东北 / 西北 / 东南 / 西南`。

### 堆叠

- 可堆叠物品由原型的 `stackable: true` 与 `max_stack` 决定；首批包括金币、生肉、皮毛、苹果、石子、木头、木棍；
- 一堆用通用容器原型 `stack` 表示：内部是真实物品实体，`count` 必须等于内部物品数；外层容器、手部、嘴部、界面都只把它算作一个实体（显示 `×N`）；
- 堆叠体自身无质量；容量按内部真实物品的递归总质量计算；堆叠体不嵌套、不参与装备/搜刮/放入容器；
- 初始世界和旧档读入时会整理散落的同质物品；转移时自动合并（最多到 `max_stack`，超出拆成多堆）；显式 `split` 会保留独立堆；
- `eat` / `cook` / `throw` / `ignite` / `extinguish` / `break` / `smash` 一次从堆中取 1 件；
- `look` 一堆显示数量、参考属性和总质量，不展开内部；把堆拆到 1 件时自动还原成普通物品；
- 读档会校验堆叠不变量，损坏的 `count`/嵌套/不同质堆会被拒绝。

### 常用命令

```
look                     # 你在哪、附近有什么、身上有什么
look 木棍                # 看一个东西（视距 6 格 / 13×13 内）
attack 哥布林            # 徒手：6 - 2 = 4（哥布林 10 → 6）
take 匕首                # 先拿起来
attack 哥布林 with 匕首   # 持械：基础伤害 + 锋利加成
break 木棍               # 折断，产生"断木棍"（质量守恒）
ignite 木棍              # 需要火种/火源；挂"燃烧"600 秒
extinguish 火把          # 提前熄灭，不扣质量
smash 玻璃瓶             # 打碎易碎品，生成玻璃碎片
forage                   # 在草丛里采野果
eat 野果                 # 吃掉回血（堆叠时只取 1 件）
move 东                  # 走一格（按玩家的速度 5 秒）
rest                     # 休息 1 分钟，回血
wait                     # 等 1 分钟，让世界行动
bag 木棍                 # 从地上直接塞进背包
throw 石子 to 哥布林      # 伤害 = 质量 × 30，东西落在目标脚下
stow 木棍 / hold 木棍    # 手 ↔ 背包
stow 木棍 2              # 只收 2 件；省略数量则整堆
put 木棍 to 木箱          # 把手上的东西放进指定容器
take 木棍 2 from 木箱     # 从指定容器拿 2 件
drop 木棍                # 放到脚下；可带数量
drop 背包                # 放下已装备的背包（内容保留）
equip 背包 / unequip 背包 # 背上 / 取下背包
loot 哥布林（尸体）      # 搜刮直接内容物（整堆搬运）
split 木棍 2             # 把一堆拆成两部分；数量必填且小于当前数量
rename 木棍 to 老伙计     # 改名（#id 保留；新名字不能含 -）
fish 鱼竿                # 水边钓鱼，60 秒，30% 成功
cook 鱼                  # 身旁火势 ≥2（柴火 3，火把 1 不够），30 秒
chop 树 with 斧头        # 树旁砍树；斧力 1.5 时 7 下倒
enter 小屋的门           # 与仓房的门配对传送
enter 老树               # 钻进树洞躲藏
place 木棍 to 墙         # 把手上物品放进地形槽（墙挂点 / 树冠）
fill 玻璃瓶              # 水边接水；瓶子 water=true
```

- `inspect`：不限距离的查看，**需要开发者模式**（见下）；
- 游戏内右侧的"命令图鉴"列出全部玩家命令；上面只是常用命令的速览。

### 世界与内容

- 一张 **50×50 的地区**：围墙、两间带门的屋子（门是配对的）、水塘、草丛、树林、土路、岩石；
- 初始有哥布林、史莱姆、稻草人、村民、野兔、鹿和三只狼；
- 有木棍、匕首、铁剑、石子、石头、玻璃瓶、火石、斧头、木头、鱼竿、鱼、烤鱼、苹果、木箱等；
- 火：可点燃木棍/木头，木棍→火把（火势 1）、木头→柴火（火势 3），烧完会减质量；
- 水：走进水里会潮湿，站着不动会逐渐溺水；可以离开水；
- 钓鱼、烤鱼、吃鱼、砍树、树桩、树洞躲藏；
- 狼：闻到烤鱼气味会狩猎 300 秒，猎物躲藏/死亡后转警惕，在 11×11 内徘徊并记得猎物；
- 玩家死亡在重生石旁满血复活，但身上的手部物品和装备背包会掉在死亡格；NPC 死亡变成可搜刮的尸体容器，战利品表内容生成在尸体里，3600 秒后尸体化尘、未取走的东西落地；
- 生物有手/嘴本体容器：手按件数、嘴默认 1 件；本体容器不可拿取/放下/搜刮，死亡时内容落地、容器本身留在尸体上；
- 背包可装备（背在背上）：装备者本人能正常使用，其他生物不能搜刮/查看；死亡后整包掉落。哥布林示例装备了生锈的匕首和装着金币的背包；动物死亡按战利品表掉落生肉（必掉）和皮毛（30%）；
- 初始木箱里的两个苹果会整理成一堆；堆叠动作、单件取用、拆堆、容量与存档都有测试覆盖；
- 里程碑面板、侧面抽屉、事件历史、单格预览、右键移动、背包窗口。

## 网页界面

- 地图是跟随你的 **13×13** 相机窗口；**3×3 内可交互**（右键朝那个方向走一步）；
- 左键点任意格子看单格预览：这一格有什么、距离、`查看 / 拿 / 打 / 搜刮` 按钮；视距外显示"看不清"；
- 右侧：持有（手上/背包）、命令图鉴、日志；底部有玩家状态栏；
- 输出分类：`[变化]`、`[提示]`、`[叙述]`、`[状态]`、`[事件]`、`[时间]`；与玩家无关的 NPC 行动会进右下角提示和"事件历史"；
- 右侧边缘"里程碑"标签点开侧面抽屉，`Esc` 或"关闭"收起，打开背包/事件历史时会自动收起；
- 保存 / 读取 / 重置按钮在输入框旁；重置有确认框并会先备份；
- 点击格子预览里也支持"查看 / 拿 / 打 / 搜刮"按钮（仅近处）；手上可装备的物品显示"装备"按钮。

## 开发者模式

- 输入 `dev`：给玩家挂上"开发者模式"状态（无倒计时、永久；命令图鉴里也有）；
- 只有带"开发者模式"状态时，`inspect <目标>` 才可用；
- 没有开发者模式时输入 `inspect` 会得到 `[提示] 条件不满足`；
- 开发者模式状态随存档保存；重置后清空；
- 目前 `inspect` 和 `dev` 都在命令图鉴里可见。

## 生物与狼

- AI 行为配置在 `content/template/ai.yaml`：每个原型有可选配置级 `bind` 和有序 `rules`（`id` / `bind` / `when` / `do`）；`do` 使用和玩家输入同一套通用意图语法，目标由查询绑定，不再有 `target: nearest` 这类 Java 枚举；
- 查询对象字段：`scope` / `where` / `order` / `limit`，候选变量是 `$it`；绑定、查询和条件都只读，效果仍全部由 `rules/` 产生；规则 id 可用于追踪；
- 普通 AI 平时乱走；看到不同阵营的生物会逃跑或贴身攻击；追击和绕障只有狼会做；
- 狼：生命 8、速度 4 秒一格、气味范围 10；
- 普通 → 闻到气味 → 狩猎（锁定猎物，300 秒）→ 目标死亡/躲藏/追不到 → 警惕（300 秒，锚点 11×11）→ 猎物重新出现 → 重新狩猎；到期回普通；
- 老树 (36,9) 是唯一树洞：`enter 老树` 躲藏，树洞一次只能待一个人；狼看不到树洞里的你。

## 目录

```text
src/main/java/com/textrpg/
├─ Main.java              控制台入口
├─ app/                   Session、SaveGame、SaveService、SaveException、BuildInfo
├─ console/               ConsoleGame（读一行 → Session → 打印）
├─ web/                   WebMain、WebServer、Viewport
└─ core/
   ├─ component/          Entity、Intent、Change、Cell
   ├─ expr/               表达式 AST / 解析 / 求值 / 内置函数
   ├─ engine/             RuleEngine、Inspector、Expander、Resolver、Applicator、ChangeRenderer、CapabilityDeriver、AiDirector
   ├─ content/
   │  ├─ base/            Yaml、ContentException
   │  ├─ catalog/         Prototype / Action / Status / Label / Symbol / Ai / Capability / Goal 表
   │  └─ load/            TemplateLoader、TerrainLoader、InstanceLoader
   └─ model/
      ├─ action/          ActionDef（语义签名）、IntentParser（通用意图语法）
      ├─ capability/      Capability、CapabilityDef、CapabilitySet、CapList
      ├─ rule/            Rule、EffectSpec、RuleLoader、EffectOp
      └─ world/           World、Containers、Stacks
```

```text
src/main/resources/
├─ content/
│  ├─ template/           prototypes / actions / statuses / labels / symbols / ai / capabilities / goals
│  └─ world/district1/    instance.yaml、terrain.yaml
├─ rules/                 combat / item / equipment / container / fire / water / place / move / time / forest / wolf / dev + index.yaml
└─ web/                   index.html、app.css、app.js
```

## 改内容不用改代码

- **加一类东西**：`content/template/prototypes.yaml`；
- **加一件具体东西/一个人**：`content/world/district1/instance.yaml`；
- **改地图**：`content/world/district1/terrain.yaml`；
- **加行为**：在 `rules/*.yaml` 加规则（新文件登记到 `rules/index.yaml`）；
- **改生物决策**：在 `content/template/ai.yaml` 写 `bind` / `rules` / `when` / `do`；不写 Java；
- **加动词**：`content/template/actions.yaml` 写语义签名（主题、角色、数量、单件语义、参数映射）+ 一条使用它的规则；
- **让物品可堆叠**：在原型的 attrs 写 `stackable: true` 和 `max_stack`；
- **加状态**：`content/template/statuses.yaml`（+ 触发规则/到期动作）；
- **加能力**：`content/template/capabilities.yaml`；
- **加里程碑**：`content/template/goals.yaml`；
- **加战利品表**：`content/template/loot.yaml`，再在生物原型的 `loot_table` 引用；
- **加表达式函数**：`core/expr/BuiltinFunctions.java`（查询作用域也在这里）。

改完重启进程（规则/模板在启动时加载）。

## 文档

开发设计文档和玩家 wiki 在本地独立的文档仓库中维护，**不在本仓库内，也不随 Release 发布**。
本 README 已覆盖启动、操作、存档、里程碑、开发者模式和当前边界；仓库里的 `docs/` 目录不会被提交。

## 当前边界

- 单个地区、单个存档位；重启前只靠自动保存/手动保存；
- 没有饥饿、口渴、睡眠、体温、负重上限、技能/经验、护甲、制作、建造、采矿、种植；
- 没有对话、任务系统、交易、货币系统、声望、阵营外交；
- 没有天气、昼夜、季节、光照、声音、墙体遮挡；
- 装备系统目前只有背包（背部装备位），无属性加成；金币可以堆叠，但还没有货币/交易系统；容器没有上锁/开合状态；
- 堆叠采用真实物品模型（内部保留 N 个真实实体），不是实体数量优化；AI 状态仍保存在实体属性/状态中，暂无独立记忆或动作结果回执；
- `inspect` 需要开发者模式 `dev`；
- 开发设计文档和玩家 wiki 不在本仓库内。

## 许可

- 本项目的代码和文档（本仓库内）采用 **MIT License**，见 [LICENSE](LICENSE)；
- `TextRPG-0.1.0.jar` 内打包了 Jackson 和 SnakeYAML，它们采用 Apache License 2.0；详见 [THIRD-PARTY-NOTICES.txt](THIRD-PARTY-NOTICES.txt)。
