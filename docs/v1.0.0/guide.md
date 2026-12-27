# XAUAT 区域计时

适用于 XAUAT_TJ 的 Paper 26.2（build 133），使用 Java 25。玩家直接进服即可使用。

## 安装

把 `XAUATRaceTimer-1.0.0.jar` 放入 XAUAT_TJ 子服的 `plugins/` 并启动服务端。配置权限为 `xauatracetimer.admin`，默认授予 OP。

## 配置路线

1. 输入 `/xauatrace wand` 领取框选工具，拿在主手，左键和右键分别选中两个对角方块。框选包括两个角点所在的方块，以及它们之间的长方体。
2. 框选起点后输入 `/xauatrace set start`。
3. 重新框选第一个途经区，输入 `/xauatrace set checkpoint 1`。继续框选并设置 `checkpoint 2`、`checkpoint 3` 等。
4. 框选终点后输入 `/xauatrace set finish`。起点、连续编号的途经点和终点齐全时，路线自动启用。

空中区域可以用 `/xauatrace pos1 x y z` 和 `/xauatrace pos2 x y z` 选择整数坐标。省略坐标时选择脚下当前位置所在的方块格。所有区域必须在同一个世界，且互不重叠。

用 `/xauatrace list` 查看区域坐标及启用状态。重新框选后执行同一个 `set` 命令即可覆盖该区域。用 `/xauatrace remove checkpoint 2` 删除指定途经区，或用 `remove start`、`remove finish` 删除起点或终点。路线保存在 `plugins/XAUATRaceTimer/route.yml`。

## 玩家体验

玩家从区域外进入起点后开始计时。按编号顺序进入各途经区，再进终点，屏幕和聊天栏会显示完赛用时，格式为 `分:秒.毫秒`。提前进入终点、跳过或再次进入已经通过的途经区会结束本次计时，并显示红色居中标题「路线错误」。

重新进入起点会开始新一轮。传送、换世界、死亡、退出、进入旁观模式或管理员修改路线会取消正在进行的计时。

## 构建

使用 JDK 25 和 Maven，运行 `mvn package`。生成的 JAR 位于 `target/`。
