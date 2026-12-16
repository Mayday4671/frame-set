# 帧集

帧集是图片与对应提示词的公开图库。前台支持筛选、图文详情、账号登录和跨设备收藏。管理后台提供用户管理、素材导入、案例编辑、审核发布和反馈处理。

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

访问 [本地图库](http://127.0.0.1:3100)。在管理后台导入并发布作品后，即可在图库中查看。

## 用户账号与收藏

通过前台侧栏底部的「登录 / 注册」可打开账号弹窗。登录后，侧栏底部显示头像和昵称。在「我的账号」可以编辑头像、昵称和简介。收藏作品、参考素材和角色组合需要先登录。旧版浏览器中保留的收藏会在登录后合并到账号。管理员可在「用户管理」查看登录方式、收藏数和账号状态，并启用或停用普通用户。停用会使该账号的现有会话失效，收藏会保留。

前台登录默认保留 30 天，关闭浏览器后重新打开仍可使用。主动退出会结束当前会话。可通过 `FRAMESET_USER_SESSION_DURATION` 调整有效期，已有会话在下次登录后采用新配置。

启用 Google 登录时，在 Google Cloud 创建类型为「Web 应用」的 OAuth 客户端，将授权重定向 URI 配置为 `http://127.0.0.1:3100/api/account/oauth2/callback/google`。部署时将地址换成站点的实际 HTTPS 地址，路径不变。在 `server/.env` 设置以下值后重启 API。 [Google OpenID Connect 配置说明](https://developers.google.com/identity/openid-connect/openid-connect)

```dotenv
FRAMESET_GOOGLE_CLIENT_ID=你的客户端ID
FRAMESET_GOOGLE_CLIENT_SECRET=你的客户端密钥
FRAMESET_GOOGLE_REDIRECT_URI=http://127.0.0.1:3100/api/account/oauth2/callback/google
```

首次使用 Google 登录会自动创建账号，并使用 Google 提供的姓名和头像作为初始资料。已编辑的昵称和头像优先显示。同邮箱已通过密码注册时，先用密码登录，在「我的账号」点击「关联 Google」。

## 管理员登录

首次启动后台前，可在 `server/.env` 配置 `FRAMESET_ADMIN_USERNAME` 和 `FRAMESET_ADMIN_PASSWORD`。密码至少 12 个字符，UTF-8 编码最多 72 字节。后台启动时按账号创建初始管理员，数据库中保存 BCrypt 哈希。已存在的账号继续使用原密码。

通过 [管理后台](http://127.0.0.1:3100/admin) 登录、查看案例统计和退出会话。后台签发 5 分钟有效的 JWT Access Token。已登录的后台页面每 5 分钟静默检查一次身份，由代理按需使用 Refresh Token 续期，切到其他标签页后仍会定时检查。关闭全部后台页面、浏览器冻结页面或断网后，距上次签发或续期满 30 分钟，刷新授权失效。签名密钥与刷新授权保存在 MariaDB，后端重启后可继续使用有效登录。

后台令牌通过 `HttpOnly` Cookie 传递，刷新、退出和其他写请求继续校验 CSRF Token。使用 HTTPS 时可设 `FRAMESET_SESSION_COOKIE_SECURE=true`，使认证 Cookie 仅随 HTTPS 传输。

后台角色合成台的服务商地址、模型和 API Key 可在「全局配置 → 后台 AI 生图」保存。服务器需设置 `FRAMESET_STUDIO_ENCRYPTION_KEY` 为独立的 32 字节密钥（Base64 编码），部署及重启时沿用同一值。密钥以 AES-256-GCM 加密入库，后台生成由服务端携带密钥。

## 导入和发布

按 [Muse 数据交付格式](docs/catalog-import-format.md) 准备 `manifest.json`，使用本地图片时另附图片文件。在「素材导入」校验、预览并导入后，到「案例管理」检查原图、提示词、来源和授权依据。缺少授权的远程图片案例先进入草稿，补齐授权后再送审。通过审核后作品会出现在公开图库，已发布的作品可从案例管理下架。前台提交的问题可以在「问题反馈」查看并处理。

`demo` 仅用于独立的本地数据库，支持测试导入。正式环境使用独立数据库，通过 `FRAMESET_DATABASE_URL`、`FRAMESET_DATABASE_USER`、`FRAMESET_DATABASE_PASSWORD` 和 `FRAMESET_MEDIA_ROOT` 配置后端，通过 `NUXT_CATALOG_API_BASE` 配置 Nuxt 的 API 上游。

## 参考图库

前台「参考图库」包含动作姿势、服装穿搭和人像发型，并提供角色配方。后台「参考图库」管理参考素材和发布状态。数据交付和批量导入请参照[参考图库导入格式](docs/reference-import-format.md)。

## 项目入口

- [后台改造交接（2026-12-12）](docs/admin-redesign-20261212.md) 包含换机启动、界面截图、模块入口及真实数据联调清单。
- `web` 放置 Nuxt 公开站点和同源 API 转发。
- `server` 放置 Spring Boot API、MyBatis-Plus 查询、Flyway 迁移和媒体读取。
- `prototype` 存放 V0.1 交互原型。
- [产品和架构方案](docs/01-product-and-architecture.md)
- [公开图库 OpenAPI](docs/catalog-api.openapi.yml)
