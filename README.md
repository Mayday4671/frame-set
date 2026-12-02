# 帧集

帧集是图片与对应提示词的公开图库。前台支持筛选、图文详情、本地收藏和问题反馈。管理后台提供登录、素材导入、案例编辑、审核发布和反馈处理。

## 本地运行

需要 Docker Compose、Java 21、Node 24 和 pnpm 11.25.0。数据库使用 MariaDB 11.8，默认只监听本机的 3307 端口。

在项目根目录启动开发数据库。

```powershell
docker compose up -d --wait db
```

从项目根目录另开一个 PowerShell 启动 API，默认监听本机 8080 端口。

```powershell
Set-Location server
.\mvnw.cmd -B -ntp package
java -jar target/frameset-server-0.1.0-SNAPSHOT.jar --spring.profiles.active=demo
```

从项目根目录再开一个 PowerShell 启动 Nuxt。

```powershell
Set-Location web
pnpm install --frozen-lockfile
pnpm dev
```

访问 [本地图库](http://127.0.0.1:3100)。可在「雨夜街角」切换组图、提示词原文和中文译文。

## 管理员登录

首次启动后台前，可在 `server/.env` 配置 `FRAMESET_ADMIN_USERNAME` 和 `FRAMESET_ADMIN_PASSWORD`。密码至少 12 个字符，UTF-8 编码最多 72 字节。后台启动时按账号创建初始管理员，数据库中保存 BCrypt 哈希。已存在的账号继续使用原密码。

通过 [管理后台](http://127.0.0.1:3100/admin) 登录、查看案例统计和退出会话。有 HTTPS 时可设 `FRAMESET_SESSION_COOKIE_SECURE=true`，使会话 Cookie 仅随 HTTPS 传输。

## 导入和发布

按 [Muse 数据交付格式](docs/catalog-import-format.md) 准备 `manifest.json`，使用本地图片时另附图片文件。在「素材导入」校验、预览并导入后，到「案例管理」检查原图、提示词、来源和授权依据。缺少授权的远程图片案例先进入草稿，补齐授权后再送审。通过审核后作品会出现在公开图库，已发布的作品可从案例管理下架。前台提交的问题可以在「问题反馈」查看并处理。

`demo` 仅用于独立的本地数据库。它通过 Flyway 加载带演示标记的图文样例，其中包括一条用于检查可见性的草稿。正式环境使用独立数据库，通过 `FRAMESET_DATABASE_URL`、`FRAMESET_DATABASE_USER`、`FRAMESET_DATABASE_PASSWORD` 和 `FRAMESET_MEDIA_ROOT` 配置后端，通过 `NUXT_CATALOG_API_BASE` 配置 Nuxt 的 API 上游。

## 项目入口

- `web` 放置 Nuxt 公开站点和同源 API 转发。
- `server` 放置 Spring Boot API、MyBatis-Plus 查询、Flyway 迁移和媒体读取。
- `prototype` 存放 V0.1 交互原型。
- [产品和架构方案](docs/01-product-and-architecture.md)
- [公开图库 OpenAPI](docs/catalog-api.openapi.yml)
