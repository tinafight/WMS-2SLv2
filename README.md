# WMS 高架库入库货位推荐 DEMO V2

这是一个可独立运行的 WMS 高架库入库货位推荐演示项目，前后端分离：

- 后端：Java 17、Spring Boot 3.4、Spring Data JPA、MySQL 8、Maven Wrapper
- 前端：Vue 3、TypeScript、Vite、Element Plus、Pinia
- 数据：Docker Compose 启动 MySQL，映射到本机 `3307`
- 页面：<http://localhost:5173>
- 后端健康检查：<http://localhost:8080/api/health>

## 环境要求

Windows 环境建议安装：

1. JDK 17 或更高版本，并确保 `java` 在 PATH 中；
2. Node.js 18 或更高版本，并确保 `npm` 在 PATH 中；
3. Docker Desktop，并确保 Linux 容器引擎正在运行。

本项目不要求预装 Maven。`mvnw.cmd` 会优先使用本机 Maven，其次在用户临时目录准备 Maven 3.9.9，最后才尝试使用 Docker 中的 Maven 镜像。

## 一键菜单

双击项目根目录的 `manage.bat`，可以选择：

```text
1. 构建项目
2. 启动服务
3. 重启服务
4. 关闭服务
5. 打开页面
0. 退出
```

菜单行为：

- 构建：前端执行 `npm install`（首次）、`typecheck`、`build`；后端执行测试并打包。
- 启动：启动并等待 MySQL 健康检查，再启动 Spring Boot JAR 和 Vite；进程 PID 与日志放在 `logs/`。
- 重启：关闭受管的前后端进程和 MySQL 容器后重新启动。后端默认会重建固定 DEMO 种子。
- 关闭：停止受管的前后端进程和 MySQL 容器，不删除 Docker 数据卷。
- 打开页面：打开 `http://localhost:5173`。

如果服务启动失败，先查看：

```text
logs/backend.log
logs/backend-error.log
logs/frontend.log
logs/frontend-error.log
```

## 手动运行

```bat
docker compose up -d mysql
mvnw.cmd -f backend\pom.xml test package
cd frontend
npm install
npm run typecheck
npm run dev -- --host 0.0.0.0
```

另开一个终端启动后端：

```bat
java -jar backend\target\wms-location-recommendation-demo.jar
```

默认后端连接：`jdbc:mysql://localhost:3307/wms_demo`，默认演示账号为 `wms_demo / wms_demo`。如需覆盖配置，可以设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`、`SERVER_PORT`。

## 演示流程

计划管理 → 开启 `PLN-001` → 批量生成托盘 → 选择集中度优先或效率优先 → 智能推荐 → 可选人工划区或逐托调整 → 完成作业。

后端启动时默认 `WMS_RESET_ON_START=true`，会在事务中清理并重建 1,400 个库位、固定库存和 20 张入库计划；浏览器刷新只读取数据库当前状态。若要保留数据库状态，可设置 `WMS_RESET_ON_START=false`。

## API

主要接口位于 `/api`：

```text
GET    /plans
POST   /plans/{id}/start
GET    /inbound-jobs/{id}
PATCH  /inbound-jobs/{id}/items/bulk-capacity
PATCH  /inbound-jobs/{id}/items/{itemId}/capacity
POST   /inbound-jobs/{id}/pallets/generate
GET    /inbound-jobs/{id}/allocation
POST   /inbound-jobs/{id}/allocation/recommend
POST   /inbound-jobs/{id}/allocation/zone-recommend
GET    /inbound-jobs/{id}/allocation/location-options
POST   /inbound-jobs/{id}/allocation/clear
PUT    /inbound-jobs/{id}/pallets/{palletId}/location
POST   /inbound-jobs/{id}/complete
GET    /health
```

推荐覆盖、库位混放确认、容量不足、INNER 不可达、重复库位和未完成分配等错误会由后端返回结构化错误，前端显示确认或重试反馈。

## 校验命令

```bat
mvnw.cmd -f backend\pom.xml test
cd frontend
npm run typecheck
npm run build
```

Docker Desktop 未运行时，后端 MySQL 联调和 `manage.bat` 的启动菜单无法完成；纯 Java 测试和前端构建仍可执行。
