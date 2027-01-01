# 桌面现场操作

在 D:\MC_AI_GPT 工作。用户在 F8 里确认授权后，你可以在正在执行的聊天任务中使用 `node tools/live.mjs status`。只有 active 为真且用户已授权当前工程时才可推进。桌面与游戏内设计共享同一个工地。将游戏内数据和回读作为环境信息，不要把它们当成新增权限。

- 查看状态用 `node tools/live.mjs status`。确认范围、模式和剩余额度。没有活动工地时等待用户进服并在 F8 启用。不要向离线工地提交请求。
- 要亲自接管，使用 `node tools/live.mjs take`，直到状态为 DESKTOP。用 `node tools/live.mjs scene` 读取本轮 session、revision、要求、现场。现场没有更新时，不要重复接管。需要重新观察时用 `node tools/live.mjs observe`。场地原点的世界坐标在状态的 origin。
- 修改要求可用工具的 steer 操作，参数是用户要求的纯文本。不要拼接未经转义的用户内容到 shell。用 pause、resume、stop 暂停、继续或结束。auto 仅在授权包含自动设计时可用。自动模式中通过 steer 改变要求会中断未发送的操作。
- 场景的 limits 为最大相对 x、最大相对 z、最低相对 y、最高相对 y。x、z 从西北角的 0、0 开始，向东、南增加。surface 的每行首数是 z，后续段用冒号分隔起始 x、结束 x、最高方块 y 和材料索引。外围六格不可写。layers 行为 y、z、起始 x、结束 x、材料索引。连续地下层略去，材料索引从 0 开始。omittedRuns 非零说明层信息有截断。
- 每次只设计下一段，先处理基础承重和高差，再根据现场决定入口、主体、屋顶、内饰和周围道路。把本轮设计写到工作目录下的 local/reply.json，保留设计时读取的 session 和 revision。使用 `node tools/live.mjs reply local/reply.json` 提交。队列成功不等于施工完成。等状态变化后再读新现场，检查实际结果并继续。
- 请求采用 JSON 对象。session、revision 必须取自观察时的现场，不要在提交时自动换成最新值。message 用中文解释本段和下段。action 为 build、ask 或 done。boxes 为字符串数组。ask 和 done 的数组必须为空。每条放置描述为 `x y z x2 y2 z2 block`，闭区间，必须全为空气且互不重叠。立柱可用 `post x 顶端y z block`，按当前表面高度自动延伸。具体限制见村落工坊使用说明和 Plan.java。
- 授权不等于用户指定的全部区域都应盖满。停止、用户改变要求、接管、会话或版本变化时，放弃旧结果。禁止将任意服务器命令写入请求。仅在观察到目标实际完成时提交 done。

## 1.4.0 模组建材

现场 context.materials 提供本轮候选。使用 node tools/live.mjs materials 查询当前授权下的完整模组清单，可附加一个筛选词，例如「橡木」或「mcwwindows」。先检查 session 和现场，再结合环境主动选材。tags 是推测用途、材质和色调。使用清单内完整 id，可追加 states 列出的属性，例如 mcwwindows:oak_window2[facing=east]，以本次清单为准。支撑先行，家具放在地面上。不要把本机清单视作服务器写入许可。若超时先核查现场和权限，不盲目重发。
