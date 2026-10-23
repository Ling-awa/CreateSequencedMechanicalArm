# 思索（Ponder）场景：怎么来的、怎么换

本文件是给**作者**看的：一个思索场景由哪几件东西组成、结构 `.nbt` 怎么导、**动力源怎么摆**、
导出后我要改哪几个数。代码在 `client/ponder/`：

| 文件 | 干什么 |
|---|---|
| `ArmPonderPlugin.java` | 把场景挂到「可编程动力臂」物品上（客户端 setup 注册，`SequencedArmClient.clientSetup`） |
| `ArmPonderScenes.java` | 脚本本体：时间线 + 文案 + 摆法常量（臂 / 两只置物台 / 齿轮 / 马达） |
| `ArmSwingInstruction.java` | 逐 tick 把姿态灌进臂（思索里方块实体不 tick，不写这条臂就是一坨死铁） |
| `ArmPonderSelfCheck.java` | 自检：注册 / 脚本能编译 / 文案键齐 / 结构 nbt 在位 |

---

## 一、先分清：思索里没有"真实运行"

场景世界是一份**假世界**（`PonderLevel`），由 `assets/<modid>/ponder/<名>.nbt` 放出来：

- 不跑方块 tick、不跑流体 tick（`SchematicLevel.java:158-165` 两个 `BlackholeTickAccess`）；
- **方块实体从不 tick**：`PonderScene.tick()` 只推进描边、`world.tick()`（粒子 + 实体）、相机、元素、指令表
  （`PonderScene.java:299-326`）；全库没有一处 `tickBlockEntities`；
- 没有玩家、没有服务端、**我们的程序解释器不跑**、没有应力计算、没有成就、没有掉落物物理。

所以场景里每一帧变化都必须是**写出来的指令**：齿轮转是拿渲染时钟乘 NBT 里的 `Speed` 算的，
皮带上的物品是 `BeltItemElement` 被摆的位，臂的走位是本模组 `ArmSwingInstruction` 每 tick 推出来的。
它教"摆法 + 会看到什么"很行，**不能替代游戏内验证**。

## 二、四件套

| 件 | 位置 |
|---|---|
| 结构 | `src/main/resources/assets/create_sequenced_mechanical_arm/ponder/arm_transfer.nbt`（gzip 的 `StructureTemplate`） |
| 注册 | `ArmPonderPlugin.registerScenes` → 场景 id `arm_transfer` |
| 脚本 | `ArmPonderScenes.transfer` |
| 文案 | `assets/create_sequenced_mechanical_arm/lang/*.json`：`create_sequenced_mechanical_arm.ponder.arm_transfer.header` + `text_1 … text_13` |

三条硬约定：

1. **场景 id 三处一致**：`arm_transfer` 同时是 nbt 文件名、`PonderPlugin` 里注册的名字、
   `scene.title(...)` 的第一个参数（它决定文案键的中段）。
2. **`text_N` 的编号 = `showText().text()` 的调用顺序**，多一条少一条都不报错、只会安静错位。
   改动脚本文案条数后必须同步 `ArmPonderScenes.TEXT_COUNT` —— 自检盯着两头（前 N 条必须在，第 N+1 条必须不在）。
3. 场景坐标 = 导出后 nbt 的**归一化坐标**，`y = 0` 是底板那一层。

## 三、动力源怎么摆（最容易被问错的一条）

**结论：臂不吃传动轴，只能被"紧贴它旁边的齿轮"带动。**

- 臂的转轴是**竖直**的（`SequencedArmBlock.getRotationAxis` = `Axis.Y`，`SequencedArmBlock:103-105`）；
- `KineticBlock.hasShaftTowards` 默认返回 false（Create 6.0.10 `KineticBlock:51-53`），
  我们和 Create 原版 `ArmBlock` 一样**不接轴**，只实现 `ICogWheel` —— 靠相邻齿轮取力
  （自家类注释 `SequencedArmBlock:58-60` 当初就是照这条写的）。

所以摆法是三段：

```
马达（竖直轴）
  │        ← 必须在齿轮的「同轴」方向：正上方或正下方
齿轮（竖直轴）
  │        ← 与臂水平相邻（同一高度、隔一格）
可编程动力臂（竖直轴）
```

不能怎么接：把传动轴横着怼到臂的侧面（**不啮合**）、或者把马达横着接在齿轮侧面（**不啮合**）。

### 转速与应力（都是源码数值，不是估的）

一次移动花 `1024 / |转速|` tick（`SequencedArmBlockEntity.tickMovementProgress`）；
臂的应力是 **2 SU/转**（我们自己注册的 `BlockStressValues.IMPACTS`，自检盯着）。

| 动力源 | 转速 | 一次移动 | 容量 |
|---|---|---|---|
| 创造马达（默认） | 16 | 64 tick ≈ 3.2 s | 16384（`AllBlocks:CREATIVE_MOTOR`），面板可调到 256 |
| 创造马达（调到 32） | 32 | 32 tick ≈ 1.6 s | 同上 |
| 手摇把手 | 32 | 32 tick | 8 × 32 = 256（我们那个彩蛋加成后 16 × 32 = 512） |
| 水车 | 8 | 128 tick ≈ 6.4 s | 32 × 8 = 256（`AllBlocks:WATER_WHEEL`） |
| 大水车 | 4 | 256 tick ≈ 12.8 s | 128 × 4 = 512（`AllBlocks:LARGE_WATER_WHEEL`） |

32 转/分时臂只吃 2 × 32 = 64 SU，上面每一个都带得动 —— 真正的差别是**快慢**。
注意手摇只有"摇着的那 10 tick"有转速，手一停网络就断、臂当场停手（这正是「自给自足」那个彩蛋的由来）。

## 四、摆法（请按这张图摆、按这张图框选导出）

俯视（`y = 0` 是底板层，上图方向 = `-z`）：

```
        x=0   x=1   x=2   x=3   x=4
       ┌─────┬─────┬─────┬─────┬─────┐
z=0    │     │     │     │     │     │
       ├─────┼─────┼─────┼─────┼─────┤
z=1    │     │     │     │     │     │
       ├─────┼─────┼─────┼─────┼─────┤
z=2    │ [B] │     │(臂) │     │ [A] │      A = 取件口置物台 (4,1,2)
       ├─────┼─────┼─────┼─────┼─────┤      B = 放件口置物台 (0,1,2)
z=3    │     │     │ 齿轮 │     │     │      臂 = 可编程动力臂 (2,1,2)
       ├─────┼─────┼─────┼─────┼─────┤      齿轮 = 小齿轮（竖直轴）(2,1,3)
z=4    │     │     │     │     │     │      马达 = 创造马达（朝下扣在齿轮上）(2,2,3)
       └─────┴─────┴─────┴─────┴─────┘
```

方块清单：

- 底板：任意一层方块铺满 `y=0` 的 5×5（`showBasePlate()` 铺的就是这一层），推荐 `minecraft:polished_andesite`；
- `create:depot` ×2：`(4,1,2)` 与 `(0,1,2)`；
- 可编程动力臂 ×1：`(2,1,2)`；
- `create:cogwheel` ×1：`(2,1,3)`（**竖直轴**：手持齿轮右键底板的顶面，默认就是竖直轴）；
- `create:creative_motor` ×1：`(2,2,3)`（右键齿轮的**顶面**放下，自动朝下、与齿轮同轴）。

**框选范围**：从 `(0,0,0)` 到 `(4,2,4)` 的整块（含底板与马达那一层，别多框、别少框）。

## 五、导出步骤

1. 进游戏，照上面摆好（创造模式、平坦地形最省事）。
2. 拿 Create 的**蓝图与笔**（`create:schematic_and_quill`），右键两个对角框住上面那个范围。
3. 保存到 `run/schematics/<随便什么名字>.nbt`。
4. 把它改名为 `arm_transfer.nbt`，放进
   `src/main/resources/assets/create_sequenced_mechanical_arm/ponder/`。
5. 重新构建客户端。自检那行会从「结构 nbt 待补」变成「结构 nbt 在位」。

## 六、你导出后可能要改的

如果实际位置与上表不同（比如你框选多了几层、底板不在 `y=0`），只改 `ArmPonderScenes` 顶部的常量：

```java
public static final BlockPos ARM_AT     = new BlockPos(2, 1, 2);
public static final BlockPos PICKUP_AT  = new BlockPos(4, 1, 2);
public static final BlockPos DROPOFF_AT = new BlockPos(0, 1, 2);
public static final BlockPos COG_AT     = new BlockPos(2, 1, 3);
public static final BlockPos MOTOR_AT   = new BlockPos(2, 2, 3);
public static final int      RPM        = 32;   // 场景里演示的转速
```

摆法以外的节奏参数：`SWING_TICKS`（一次摆动几 tick，默认 32 = 真机 32 转/分时的 `1024 / 32`）。

## 七、怎么验证

- 客户端日志里的一行：`[selfcheck] 思索场景: OK（arm_transfer 已挂到动力臂，文案 13/13 齐，结构 nbt 在位）`；
- 游戏内：鼠标放在动力臂物品上按住思索键（默认 `W`）；
- 或直接开场景：`/ponder create_sequenced_mechanical_arm:arm_transfer`；
- 改了文案/脚本想立刻看效果：`/ponder reload`（客户端重新加载所有插件）。

## 八、已知限制

- 臂的摆动是**我们算的**（`SequencedArmBlockEntity.poseAt` 同一份实现），不是真机录制；
- 场景里的物品是假物件：`createItemOnBeltLike` / `removeItemsFromBelt` 只在置物台上摆样子；
- 场景里的齿轮/马达只是**看得见的转**：假世界没有动力网络，转速来自 `setKineticSpeed` 写进 NBT 的 `Speed`，
  与"臂真的在转"没有关系（臂的走位由 `ArmSwingInstruction` 单独推）。
