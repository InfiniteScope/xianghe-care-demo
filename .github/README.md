<div align="center">

<img src="../frontend/public/leaf.svg" width="52" alt="祥和颐养中心院徽">

# 祥和颐养中心

**一张入住单，串起长者在院的每一天。**

`v0.2.0`　 `Java 17`　 `Spring Boot 3`　 `Vue 3`　 `MySQL 8`　 [**MIT**](../LICENSE)

[功能模块](#功能模块)　·　[界面实录](#界面实录)　·　[从源码启动](#从源码启动)　·　[部署与演示](../docs/一期实施/部署说明.md)　·　[首版静态原型](https://infinitescope.github.io/xianghe-care-demo/)

![0.2.0 登录页，长者、家属与院内工作人员共用入口](screenshots/0.2.0/login-1366.png)

</div>

## 项目介绍

祥和颐养中心是一个面向单院日常运营的面向对象编程实训项目。前台用它查空床、办入住和退住，护理员按实际服务时间记录照护，长者与家属从各自的视角了解在院生活。五种身份共用一个登录入口，服务端按院区、岗位、护理分工和本次入住授权控制访问。

如果上午有人退住，下午同一张床就住进了另一位长者，昨天的护理应该归谁？系统把每条护理关联到**当次入住单**。换床、再住或换护理员后，工作人员仍能沿着原单查到当时的记录和更正经过。

> 仓库中的前后端和下方截图来自 **0.2.0**。GitHub Pages 保留了第一版浏览器模拟流程。体验并发办理与数据保存，请在本机启动应用并使用模拟资料。

## 功能模块

| 模块 | 主要使用者 | 关键行为 |
| --- | --- | --- |
| 房间与床位 | 前台、院方管理员 | 按楼层、空床或姓名查找，查看入住率及可用床位。 |
| 入住登记 | 前台 | 填单不锁床，提交时检查床位和长者是否已在住。遇到冲突可保留资料换床。 |
| 日常护理 | 护理员、长者 | 护理员为负责的长者登记项目和实际发生时间。长者可按服务日查看、申请核对。 |
| 核验与共享 | 前台、长者、家属 | 前台向家属答复前核验并回拨。家属自助查看授权摘要，长者可随时撤回。 |
| 退住与交接 | 前台 | 确认搬离、交接和对账，差异逐笔移交后即可办结。腾床与停止共享同时生效。 |
| 院务与复核 | 院方管理员 | 调配护理员，查看趋势和操作日志。获主管授权后可复核换岗前记录，保留原文和更正理由。 |

## 界面实录

下图均取自本机浏览器的模拟数据环境。点击截图可查看原图。

| 长者 · 大字与常用操作 | 家属 · 照护时间线 | 护理员 · 负责的长者 |
| :---: | :---: | :---: |
| ![长者查看今天的照护并管理授权](screenshots/0.2.0/elder-390.png) | ![家属查看当天照护摘要](screenshots/0.2.0/family-390.png) | ![护理员查找尚未登记的长者](screenshots/0.2.0/care-390.png) |

| 前台 · 按楼层找空床 | 院方 · 查看入住率和近七天护理趋势 |
| :---: | :---: |
| ![前台房间床位工作台](screenshots/0.2.0/desk-1366.png) | ![院务概览](screenshots/0.2.0/admin-1366.png) |

<details>
<summary>查看手机横屏下的前台工作台 · 844 × 390</summary>

侧边导航移至顶部，楼层筛选、可用床位和入住入口保留在同一屏。

![横屏下的房间床位和入住入口](screenshots/0.2.0/desk-844.png)

</details>

## 技术结构

| 层次 | 实现 |
| --- | --- |
| 客户端与管理端 | [Vue 3 + TypeScript](../frontend/src)，按角色加载页面，Vite 负责开发和构建。 |
| 业务服务 | [Spring Boot 3](../backend/src/main/java/cn/xianghe)，由 Controller 接收请求，Service 校验权限及控制事务，Mapper 负责读写。 |
| 数据存储 | MyBatis-Plus + MySQL 8。[建表脚本](../backend/src/main/resources/schema.sql)使用院区内的在住床位和在住长者唯一约束防止重复分配。 |
| 交付方式 | 网页与 API 同源，前端构建结果随一个 JAR 分发。提供 Windows 和 macOS 启动脚本。 |

## 从源码启动

准备 JDK 17、Maven 3.9、Node.js 24 和 MySQL 8。在仓库根目录执行以下命令。Maven 会将构建好的前端资源打进 JAR，因此先构建前端。

```sh
npm ci --prefix frontend --no-audit --no-fund
npm --prefix frontend run build
mvn -B -ntp -f backend/pom.xml clean package
```

1. 按[部署说明](../docs/一期实施/部署说明.md)开头的 SQL 准备本机空库和专用账号，给本机账号设置独立口令。默认连接 `127.0.0.1:3306/xianghe`。
2. 在仓库根目录运行启动脚本。macOS 使用 `zsh start.command`，Windows PowerShell 使用 `.\start.cmd`。按提示输入数据库口令。
3. 打开[本机应用](http://127.0.0.1:8080/)。首次启动会生成 `.local/users.properties`，其中列出本机模拟账号的随机密码。复用数据库时请保留对应的账号文件。

### 试一次并行入住

在两个独立浏览器会话中分别用 `desk` 和 `desk2` 登录，同时选择 202-1 床并填写两位不同的模拟长者。填单期间不占床。先提交成功者入住，另一人可以保留资料换床。

## 开发和验证

- [前端](../frontend/src)使用 Vue 3 和 TypeScript。运行 `npm --prefix frontend run dev` 时，Vite 将 `/api` 转发到本机后端。用 `APP_PORT` 指定后端端口。
- 默认 Maven 构建执行单元测试。运行 [MySQL 集成测试](../backend/src/test/java/cn/xianghe/WorkflowTest.java)前，另建专用本机库 `xianghe_test`，为测试账号授予该库权限，设置 `DB_USER`、`DB_PASSWORD`、`DB_PORT` 和 `XH_MYSQL_TEST=yes`，执行 `mvn -B -ntp -f backend/pom.xml test`。
- [浏览器回归脚本](../frontend/tests)默认使用 Edge。写入用例仅用于本机独立模拟实例，使用 18080 或 18081 端口。请勿对共享环境运行。
- 可选打包需要 Python 3。构建成功后执行 `python3 tools/package.py`，生成 `release/xianghe-0.2.0.zip`。界面图库工具 `tools/preview.py` 另外依赖本机验收截图，构建应用时无需运行。

请只录入模拟数据。账号文件、数据库、密钥、试用环境配置和组内课程材料均不随源码分发。

## 许可证

项目采用 [MIT License](../LICENSE)。依赖库遵循各自的许可证。
