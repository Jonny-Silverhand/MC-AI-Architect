# 村落工坊 · MC_AI_Architect

Minecraft Java 1.20.1 / Forge 47.4.10 客户端模组，当前版本 1.4.0。

按 F8 勘察地形、查看本人坐标和框选工地。地图与金框按世界和维度保存在本机。确认施工范围后，可在桌面协作，或主动开启游戏内 Codex 设计。施工逐段核对现场，支持暂停和调整要求。

![离线模拟地图](dist/workshop-preview.png)

## 智能材料库

按 F8 点击「材料库」查看当前连接的模组建材。工坊依据现场、风格和施工阶段推荐材料，支持桌面和游戏内 Codex 两种设计方式。模组方块需通过注册表、属性和放置检查。详见下方使用说明。

## 构建

Windows 环境需要 JDK 17、Node.js、PowerShell 和已安装的对应 Forge 客户端依赖。将下面的路径替换为本机实际目录。

~~~powershell
./build.ps1 -Game "D:\Games\.minecraft" -Jdk "C:\Java\jdk-17"
node test/live.mjs
~~~

构建脚本会运行离线测试。退出游戏后，将 dist 生成的单个模组 JAR 放入实例 mods 目录。可在 local/game.txt 写入本机 .minecraft 路径作为默认设置，该文件不提交。

## 使用

- [游戏内操作、缓存和权限说明](村落工坊使用说明.md)
- [桌面协作接口](tools/live-guide.md)

桌面接口默认使用 D:\MC_AI_GPT\local\live，请将项目放在 D:\MC_AI_GPT 或在编译前同步调整 LiveProject.DIR。不要把工作目录开放给不受信任的程序。多人游戏请先取得服主许可，使用有相应指令权限的创造模式角色。施工前建议备份世界，停止不会撤销已放置的方块。
