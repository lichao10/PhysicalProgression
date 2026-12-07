# Physical Progression 公共 API v1

[English](API.md)

## 引入依赖

下载 [PhysicalProgression-api-1.1.0.zip](https://github.com/lichao10/PhysicalProgression/releases/download/v1.1.0-universal-neoforge/PhysicalProgression-api-1.1.0.zip)，将其中的 JAR 解压到 NeoForge 项目的 `libs` 目录。SDK 使用 Java 21 字节码，开发时仍须使用目标游戏版本要求的 JDK 和 Minecraft 依赖。

```groovy
dependencies {
    compileOnly files("libs/PhysicalProgression-api-1.1.0.jar")
}
```

开发运行环境、联机客户端和服务端均安装完整通用模组。不要将 SDK 放进 `mods`，也不要将其打包进附属模组。若附属必须依赖本模组，可在 neoforge.mods.toml 中加入以下内容，将 `your_addon` 改为附属的模组 ID。

```toml
[[dependencies.your_addon]]
modId="physical_progression"
type="required"
versionRange="[1.1.0,2.0.0)"
ordering="AFTER"
side="BOTH"
```

## 记录一次有效训练

模组初始化完成后，在逻辑服务端主线程调用。服务端须校验动作和训练结果，自行确定消耗量，用来源模组、玩家和唯一成绩编号生成稳定的 UUID。同一笔重试必须沿用原 UUID。

```java
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import physical_progression.api.PhysicalProgressionAPI;

final class Workout {
    static PhysicalProgressionAPI.Result onPull(ServerPlayer player, UUID validatedResultId) {
        var api = PhysicalProgressionAPI.get();
        var cost = new PhysicalProgressionAPI.ResourceCost(3, 0, 1, 1);
        var training = new PhysicalProgressionAPI.Training(
            validatedResultId, PhysicalProgressionAPI.Exercise.PULL, cost, 2.0);
        return api.recordTraining(player, training);
    }
}
```

## 调用约定

- `getResources(player)` 读取全身体力、腿部、左臂、右臂的当前值和上限，左右以角色身体为准。`getAttributes(player)` 读取十二项能力。`getTrainingState(player)` 读取活动、全身训练负荷和计时、攀爬及力竭状态。单独闭气或手臂训练时，全身负荷可能为零。活动字符串仅供显示，未来可能增加。所有快照均不可修改，更新时请重新读取。
- 每次动作**只选一个入口**。`tryConsume(player, id, cost)` 只扣资源。`recordTraining(player, training)` 一次扣费并记录训练刺激，成长沿用正常休息结算规则。成功记录不保证升级。请避免为同一效果另加属性修饰符。
- 每项消耗必须是 0 到 100000 之间的有限数值，至少一项为正。训练必须消耗全身体力。CARDIO 和 LOWER_BODY 还要消耗腿力，UPPER_BODY 和 PULL 至少消耗一侧臂力，FULL_BODY 同时消耗腿力和至少一侧臂力。阻力为 0.1 到 8 的有限倍率，需先将器械重量换算为倍率。非法数值触发 IllegalArgumentException，必填对象不能为空。
- APPLIED 表示全部扣费成功。DUPLICATE 表示该玩家已结算该编号。两个入口共享每位玩家最近 128 次成功记录，随存档保存。附属还应持久化自己的处理进度，首次接入时跳过历史记录。
- INSUFFICIENT 表示资源不足，所有资源保持原值。死亡、已移除、创造、旁观、飞行或滑翔时返回 INELIGIBLE。允许坐在器械上训练。两种失败均不占用编号。初始化前获取服务或在服务端主线程外访问玩家数据会触发 IllegalStateException。
- 接入器械模组时，请过滤练习、辅助和无效成绩，每项永久属性只由一方提供。事后读取成绩无法阻止玩家开始训练。如果对方提供开始前的回调，可提前检查资源。

## 兼容性和许可

从 1.1.0 起，六个版本共用 `physical_progression.api.PhysicalProgressionAPI` 及其嵌套类型，API_VERSION 为 1。1.x 保留已发布的公共调用签名，枚举值可能扩展，请处理未知值。请勿继承实现类或依赖内部包名和 Mixin。Minecraft 和加载器兼容性需单独核对。SDK 与本模组原创内容采用 MIT 许可，第三方模组保留各自许可。
