# 祥和颐养中心

**0.2.0** · [本机安装与演示步骤](../docs/一期实施/部署说明.md) · [浏览第一版交互原型](https://infinitescope.github.io/xianghe-care-demo/)

面向对象编程实训项目。Vue 3 提供面向长者、家属的客户端和院内管理端，Spring Boot 3 通过同一入口提供网页和 API。系统用模拟资料演示从入住、护理到退住的完整流程。

GitHub Pages 仍展示第一版静态原型。要体验 0.2.0 的并发办理、权限校验和数据保存，请按下方步骤启动本地服务。

| 身份 | 可试用的操作 |
| --- | --- |
| 长者 | 切换大字模式，查阅本人护理记录，申请核对或撤回共享 |
| 家属 | 查看本次入住已授权的照护摘要 |
| 前台 | 选床入住、核验后代查、变更联系方式、办理退住并移交差账 |
| 护理员 | 查看负责的长者，按实际护理时间登记服务 |
| 院方管理员 | 查看院务、调配人员、查阅日志，获护理主管授权后复核争议记录 |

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

**试一次并行入住**　在两个独立浏览器会话中分别用 `desk` 和 `desk2` 登录，同时选择 202-1 床并填写两位不同的模拟长者。填单期间不占床。先提交成功者入住，另一人可以保留资料换床。

## 开发和验证

- [后端](../backend/src/main/java/cn/xianghe)按认证、入住、护理和院务划分模块，使用 MyBatis-Plus 访问 MySQL。[建表脚本](../backend/src/main/resources/schema.sql)随应用启动执行。
- [前端](../frontend/src)使用 Vue 3 和 TypeScript。运行 `npm --prefix frontend run dev` 时，Vite 将 `/api` 转发到本机后端。用 `APP_PORT` 指定后端端口。
- 默认 Maven 构建执行单元测试。运行 [MySQL 集成测试](../backend/src/test/java/cn/xianghe/WorkflowTest.java)前，另建专用本机库 `xianghe_test`，为测试账号授予该库权限，设置 `DB_USER`、`DB_PASSWORD`、`DB_PORT` 和 `XH_MYSQL_TEST=yes`，执行 `mvn -B -ntp -f backend/pom.xml test`。
- [浏览器回归脚本](../frontend/tests)默认使用 Edge。写入用例仅用于本机独立模拟实例，使用 18080 或 18081 端口。请勿对共享环境运行。
- 可选打包需要 Python 3。构建成功后执行 `python3 tools/package.py`，生成 `release/xianghe-0.2.0.zip`。界面图库工具 `tools/preview.py` 另外依赖本机验收截图，构建应用时无需运行。

请只录入模拟数据。账号文件、数据库、密钥、试用环境配置和组内课程材料均不随源码分发。
