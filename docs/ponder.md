# 思索（Ponder）场景：怎么来的、怎么换

本文件是给**作者**看的：一个思索场景由哪几件东西组成、结构 `.nbt` 怎么导、导出后我要改哪几个数。
代码在 `client/ponder/`：

| 文件 | 干什么 |
|---|---|
| `ArmPonderPlugin.java` | 把场景挂到「可编程动力臂」物品上（客户端 setup 注册，`SequencedArmClient.clientSetup`） |
| `ArmPonderScenes.java` | 脚本本体：时间线 + 文案 + 摆法常量（`ARM_AT` / `PICKUP_AT` / `DROPOFF_AT`） |
| `ArmSwingInstruction.java` | 逐 tick 把姿态灌进臂（思索里方块实体不 tick，不写这条臂就是一坨死铁） |
| `ArmPonderSelfCheck.java` | 自检：注册 / 脚本能编译 / 文案键齐 / 结构 nbt 在位 |

---

## 一、先分清：思索里没有"真实运行"

场景世界是一份**假世界**（`PonderLevel`），由 `assets/<modid>/ponder/<名>.nbt` 放出来：

- 不跑方块 tick、不跑流体 tick（`SchematicLevel.java:158-165` 两个 `BlackholeTickAccess`）；
- **方块实体从不 tick**：`PonderScene.tick()` 只推进描边、`world.tick()`（粒子 + 实体）、相机、元素、指令表
  （`PonderScene.java:299-326`）；全库没有一处 `tickBlockEntities`；
- 没有玩家、没有服务端、**我们的程序解释器不跑**、没有应力、没有成就、没有掉落物物理。

所以场景里每一帧变化都必须是**写出来的指令**：齿轮转是拿渲染时钟乘 NBT 里的 `Speed` 算的，
皮带上的物品是 `BeltItemElement` 被摆的位，臂的走位是本模组 `ArmSwingInstruction` 每 tick 推出来的。
它教"摆法 + 会看到什么"很行，**不能替代游戏内验证**。

## 二、四件套

| 件 | 位置 |
|---|---|
| 结构 | `src/main/resources/assets/create_sequenced_mechanical_arm/ponder/arm_transfer.nbt`（gzip 的 `StructureTemplate`） |
| 注册 | `ArmPonderPlugin.registerScenes` → 场景 id `arm_transfer` |
| 脚本 | `ArmPonderScenes.transfer` |
| 文案 | `assets/create_sequenced_mechanical_arm/lang/*.json`：`create_sequenced_mechanical_arm.ponder.arm_transfer.header` + `text_1 … text_10` |

三条硬约定：

1. **场景 id 三处一致**：`arm_transfer` 同时是 nbt 文件名、`PonderPlugin` 里注册的名字、
   `scene.title(...)` 的第一个参数（它决定文案键的中段）。
2. **`text_N` 的编号 = `showText().text()` 的调用顺序**，多一条少一条都不报错、只会安静错位。
   改动脚本文案条数后必须同步 `ArmPonderScenes.TEXT_COUNT` —— 自检盯着两头（前 N 条必须在，第 N+1 条必须不在）。
3. 场景坐标 = 导出后 nbt 的**归一化坐标**，`y = 0` 是底板那一层。

## 三、摆法（请按这张图摆、按这张图框选导出）

俯视（`y = 0` 是底板层，上图方向 = `-z`）：

```
        x=0   x=1   x=2   x=3   x=4
       ┌─────┬─────┬─────┬─────┬─────┐
z=0    │     │     │     │     │     │
       ├─────┼─────┼─────┼─────┼─────┤
z=1    │     │     │     │     │     │
       ├─────┼─────┼─────┼─────┼─────┤
z=2    │ [B] │     │(臂) │     │ [A] │      A = 取件口径置物台(4,1,2)
       ├─────┼─────┼─────┼─────┼─────┤      B = 放件口径置物台(0,1,2)
z=3    │     │     │     │     │     │      臂 = 可编程动力臂(2,1,2)
       ├─────┼─────┼─────┼─────┼─────┤
z=4    │     │     │     │     │     │
       └─────┴─────┴─────┴─────┴─────┘
```

方块清单：

- `minecraft:polished_andesite`（或任意你喜欢的一层）铺满 `y=0` 的 5×5 —— `showBasePlate()` 铺的就是这一层；
- `create:depot` ×2：`(4,1,2)` 与 `(0,1,2)`；
- 可编程动力臂 ×1：`(2,1,2)`。

**框选范围**：从 `(0,0,0)` 到 `(4,0,4)` 的整块（含底板那一层，别多框、别少框）。
框得再高一点也行 —— 只要底板是 `y=0`、臂是 `y=1`，脚本里的常量就还是对的。

## 四、导出步骤

1. 进游戏，照上面摆好（创造模式、平坦地形最省事）。
2. 拿 Create 的**蓝图与笔**（`create:schematic_and_quill`），右键两个对角框住 5×5×1 的范围。
3. 保存到 `run/schematics/<随便什么名字>.nbt`。
4. 把它改名为 `arm_transfer.nbt`，放进
   `src/main/resources/assets/create_sequenced_mechanical_arm/ponder/`。
5. 重新构建客户端。自检那行会从「结构 nbt 待补」变成「结构 nbt 在位」。

## 五、你导出后可能要改的

如果实际位置与上表不同（比如你框选多了两层、底板不在 `y=0`），只改 `ArmPonderScenes` 顶部这三个常量即可：

```java
public static final BlockPos ARM_AT     = new BlockPos(2, 1, 2);
public static final BlockPos PICKUP_AT  = new BlockPos(4, 1, 2);
public static final BlockPos DROPOFF_AT = new BlockPos(0, 1, 2);
```

摆法以外的节奏参数：`SWING_TICKS`（一次摆动几 tick，默认 32 = 真机 32 转/分时的 `1024 / 32`）。

## 六、怎么验证

- 客户端日志里的一行：`[selfcheck] 思索场景: OK（arm_transfer 已挂到动力臂，文案 10/10 齐，结构 nbt 在位）`；
- 游戏内：鼠标放在动力臂物品上按住思索键（默认 `W`）；
- 或直接开场景：`/ponder create_sequenced_mechanical_arm:arm_transfer`；
- 改了文案/脚本想立刻看效果：`/ponder reload`（客户端重新加载所有插件）。

## 七、已知限制

- 臂的摆动是**我们算的**（`SequencedArmBlockEntity.poseAt` 同一份实现），不是真机录制；
- 场景里的物品是假物件：`createItemOnBeltLike` / `removeItemsFromBelt` 只在置物台上摆样子；
- 传动件（轴、齿轮箱）目前没进这份 nbt，所以场景里"转速"只在文案里讲；
  以后要画面也对，把传动件加进框选范围、并给它们写 `setKineticSpeed` 即可。
