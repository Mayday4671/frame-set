# 帧集后台改造交接 · 2026-12-12

**下一步先用家里的 Spring Boot 和 MariaDB 验证登录、统计、列表和详情。** UI 改造已写入正式项目，代码提交为 `53a6fc0`，基线为 `dd49aa3`。这次没有部署、迁移业务数据或修改数据库结构。家里能看到多少条记录，取决于所连数据库和媒体目录。

## 给下一次 Codex 的第一条消息

> 先读 `docs/admin-redesign-20261212.md` 和仓库中的开发约定，检查工作区，确认当前分支已包含 `53a6fc0`。沿用这版界面，先完成下文 P0 真实接口联调，保留已有本地配置和数据。优先复用正在运行的本地服务，缺少业务数据时把环境问题与代码问题分开报告。用真实返回值核对工作台、案例、纯提示词、三套参考库和弹窗返回路径。能复现的问题就修复并回归，记录测试环境、通过项、阻塞项和修改文件。不要把预览数据写进应用，不要在业务库做测试写入或触发对外同步。

## 1. 换电脑先确认版本和数据

从仓库根目录执行。首次获取可用 `git clone https://github.com/Mayday4671/frame-set.git`。已有副本先看状态，保留家里未提交的修改。以下更新命令适用于工作区干净并已在 `main` 的情况。

```powershell
git status --short --branch
git pull --ff-only origin main
git log -3 --oneline
git merge-base --is-ancestor 53a6fc0 HEAD
$LASTEXITCODE
```

最后一条返回 `0` 表示包含 UI 改造。若有分叉，先比较双方提交，避免强制覆盖。交接文档与截图在代码之后单独提交。

| 环境 | 数据来源及用途 |
| --- | --- |
| 这次的只读预览 | 本机 `47374` 是编译后的 Nuxt，`47373` 是临时模拟 API。统计、用户、案例和图片均为预览样本，不能验证真实登录、写入或第三方服务。两个端口和临时脚本都不随 Git 迁移。 |
| 家里常规开发环境 | 浏览器访问 [本地后台](http://127.0.0.1:3100/admin)，Nuxt 通过同源 `/api/admin/*` 转发到 Spring Boot，默认 `127.0.0.1:8080`。API 使用 MariaDB 与配置的媒体目录。无需把页面从模拟模式改回去。 |
| 新建隔离库 | 可以检查真实接口、空状态、默认字典及测试数据。新建的库不会自动同步其他电脑上的业务案例或截图中的统计量。 |

**Git 不包含** `server/.env`、数据库、Docker 数据卷、`server/media/` 或自定义媒体目录。若要复现同一批业务数据，需有对应的数据库备份、媒体文件和本地配置。旧版源码可从 `dd49aa3` 取回。原机另存的 `FrameSet-source-dd49aa3.zip` 只备份了受 Git 管理的源码。

## 2. 在家启动

已有可用服务时先核实版本与上游，避免重复起进程。项目使用 JDK 21、Node 24、pnpm 11.25.0 和 MariaDB 11.8。以下 PowerShell 终端都从项目根目录开始。按本机约定设置包缓存和临时目录。

### 先选定数据库

- **复用已有开发库时**，核对 `server/.env` 的 `FRAMESET_DATABASE_URL`、`FRAMESET_DATABASE_USER`、`FRAMESET_DATABASE_PASSWORD`、`FRAMESET_MEDIA_ROOT` 和 `FRAMESET_PORT`。Spring Boot 相对当前工作目录读取 `./.env`，媒体默认在 `./media`。必须从 `server` 启动才与这里的相对路径一致。启动可能执行 Flyway 迁移，先确认数据库归属与备份。不要向现有库重放 `scripts/01_schema.sql`、`scripts/02_default_data.sql`，其中有指定库名及删除、重写数据的操作。
- **新建隔离库时**，确认 `3307` 端口与 Compose 的 `frameset-db` 卷没有被已有业务占用，再在根目录运行 `docker compose up -d --wait db`。默认地址为 `jdbc:mariadb://127.0.0.1:3307/frameset`。只对独立开发库用 `demo` 配置。Compose 读取项目根目录的环境变量，后端另读 `server/.env`，自定义密码时两边要一致。不要删除已有卷。
- 新库启动前，先在 `server/.env` 配置**初始管理员**的 `FRAMESET_ADMIN_USERNAME` 和 `FRAMESET_ADMIN_PASSWORD`。用户名默认 `admin`，初始密码至少 12 个字符且 UTF-8 不超过 72 字节。密码为空不会自动建号，已存在的用户不会被重置。本地 HTTP 检查 `FRAMESET_SESSION_COOKIE_SECURE` 未被设为 `true`。
- 复用**已加密的生图配置或云盘令牌**时须保留原 `FRAMESET_STUDIO_ENCRYPTION_KEY`（32 字节的 Base64 表示）。测试副本不要启用真实 Drive 凭据，已授权且配置完整时定时任务可能自动上传排队文件。不要把密钥、账号密码、Cookie 或数据库转储提交到仓库。

### 在终端 A 启动后端

```powershell
Set-Location server
java -version
.\mvnw.cmd -B -ntp package
if ($LASTEXITCODE -ne 0) { throw '后端构建失败，请检查日志' }
java -jar target/frameset-server-0.1.0-SNAPSHOT.jar
```

若选择上面的独立 Compose 测试库，用 `java -jar target/frameset-server-0.1.0-SNAPSHOT.jar --spring.profiles.active=demo` 替换最后一行。旧库历史不一致时先查 `flyway_schema_history`，不要跳过失败的迁移。本次改造没有新增 SQL 迁移。

### 在终端 B 启动前端

```powershell
Set-Location web
node --version
pnpm.cmd --version
pnpm.cmd install --frozen-lockfile
if ($LASTEXITCODE -ne 0) { throw '前端依赖安装失败，请检查版本及日志' }
$env:NUXT_CATALOG_API_BASE = 'http://127.0.0.1:8080'
pnpm.cmd dev
```

若 API 端口有调整，同步修改上游地址，末尾不加 `/api`。访问 [管理员登录](http://127.0.0.1:3100/admin/login)。浏览器请求应走 `3100` 同源代理，服务端上游由 `web/nuxt.config.ts` 和环境变量决定。只更新 Nuxt 而继续用旧 Java 包，会导致新增的参考标签筛选不生效。

## 3. 联调顺序与验收条件

### P0 · 先确认真实数据链路

- [ ] 在独立浏览器会话打开 `/admin`。匿名访问 `/api/admin/auth/me` 应为 401，页面进入登录。登录后 `me` 返回 200，刷新页面仍能读到账号。排查 503 先比较 `8080` 直连与 `3100` 代理结果。遇到 403 检查 CSRF、滑块验证和 Cookie，保留现有鉴权流程。
- [ ] 对照 `/api/admin/overview`、`/api/admin/overview/trend`、`/api/admin/cases?page=1&pageSize=10&promptOnly=false` 及 `promptOnly=true` 的返回。图文总数按 `totalCases - promptOnlyCases` 计算，草稿队列可能包含纯提示词。优先核对字段与筛选条件，空库允许显示 0。
- [ ] 从工作台选择 7 天，分别打开最近案例、待处理草稿、新增案例，关闭后应回工作台且保留 7 天。再从有筛选、分页的列表打开详情，切换图片与提示词，取消编辑、关闭弹窗，核对原列表状态。找不到本地图时先检查媒体根目录和对应文件。
- [ ] 三套参考图库选择有数据的真实标签，验证列表、总数、翻页、导出 ZIP 和清空筛选。对照清单内素材 ID 与标签，不能只看下载成功。确认错误图库的标签返回 400。无可用样本时记录为待验证。
- [ ] 走一遍其余模块、浅色/深色、侧栏收展和 `Ctrl+K`，核对浏览器控制台及网络错误。复查大屏布局，并回归前台图库、前台角色配方和账号会话。

### P1 · 用隔离数据验证写入

- [ ] 新增一条带本地 JPG/PNG 的草稿和一条纯提示词，保存、重新打开、编辑、取消、再加载。查列表、工作台和侧栏计数是否一起更新。仅在测试库验证上下架、批量操作、导入重复预检及失败重试。
- [ ] 在测试账号和测试条目上覆盖反馈处理、用户启停、字典、配置保存和恢复。参考素材导入按 `library + source.key + externalId` 更新已有记录，避免拿现有素材当试验品。
- [ ] 只有明确要使用相应账号和服务时，再测真实 X 抓取、AI 优化与生图、保存案例、Google 授权、文件夹选择、上传及重试。生图可能计费，保存案例可能触发云盘同步。详见[云盘配置](studio-google-drive.md)。

## 4. 改了什么，去哪里继续

保留现有 Nuxt 4、Vue 3、Tailwind CSS 4、项目内 shadcn-vue 组件、Reka UI 及 Lucide 图标。新增 `@types/node` 为开发依赖。没有引入第二套后台框架。下表中页面路径相对于 `web/app/pages/admin/`，组件位于 `web/app/components/`。

| 模块和路由 | 入口与关键行为 |
| --- | --- |
| 导航和登录 `/admin/login` | `web/app/layouts/admin.vue`、`login.vue`、`AdminCommandPalette.vue`、`AdminLoginArtwork.vue`。左侧分组导航、顶栏路径、快捷搜索与主题切换。 |
| 工作台 `/admin` | `index.vue`、`AdminWorkbench.vue`、`AdminTrendChart.vue`。图文指标、7/14/30 天趋势、草稿队列、最近案例与导入。 |
| 案例、纯提示词 `/admin/cases`、`/admin/prompts` | `cases.vue`、`cases/[id].vue`、`cases/new.vue`、`AdminCaseList.vue`、`AdminCaseGalleryGrid.vue`、`AdminCaseEditorForm.vue`。在 `nuxt.config.ts` 的 `pages:extend` 复用两套路由。`promptOnly` 区分内容，`view=table` 切表格，`from=workbench` 保留工作台背景和返回路径。 |
| 合成台 `/admin/studio` | `studio.vue` 使用 `CharacterStudio.vue` 的 `admin` 分支，涉及主图、人像、服装、姿势、配方、模型参数、结果预览和 `AdminStudioCaseSave.vue`。共享组件变更也要检查前台 `/references/studio`。 |
| 素材导入 `/admin/imports` | `imports.vue`、`AdminImportHistory.vue`、`AdminXPostImport.vue`、`AdminXPostBatchImport.vue`。清单上传、校验预览、确认入库、历史记录、X 单条与批量流程。 |
| 问题反馈、用户、字典 | `/admin/feedback`、`/admin/users`、`/admin/dictionaries` 对应同名 Vue 页面。列表查询、分页、查看详情和操作确认均需保留。 |
| 动作、穿搭、人像 | `/admin/references/pose`、`/admin/references/costume`、`/admin/references/portrait` 共享 `references/[library].vue`、`AdminReferenceDetail.vue`、`AdminReferenceImages.vue`、`AdminReferenceEditor.vue`。支持画廊、表格、多选、详情和 JSON 导入。 |
| 全局配置 `/admin/settings` | `settings.vue`、`AdminSettingGroupCard.vue`、`AdminAiOptimizerCard.vue`、`AdminStudioImageSettingsCard.vue`、`AdminStudioDriveCard.vue`。区分常规设置、提示词优化、生图服务商和云盘同步，注意密钥遮蔽及取消编辑。 |

### 延续已经确定的交互

- 当前模块由侧栏与顶栏路径说明。内容区不再重复大标题，保留读屏标题。不要再加大号返回箭头。详情、新增、编辑用居中弹窗，保留列表背景、关闭和取消。合成台、导入向导仍是完整工作区。
- `AdminDrawer.vue` 沿用原组件名，实际由 `admin-workspace.css` 居中显示。案例和参考图库主要使用 `UiDialog`。弹窗内容过长时滚动内部区域，保证关闭及底部操作可达。
- 公共样式在 `web/app/assets/css/admin-workspace.css`，案例用 `admin-cases.css`，用户、反馈、字典和配置用 `admin-ops.css`。共享样式 `main.css` 也影响前台。Logo 由 `web/public/frameset.svg`、`FrameSetMark.vue` 和 `web/app/app.vue` 共用，登录图为 `web/app/assets/images/admin-login/atrium.webp`。
- 目标按浏览器**内容视口**验收，100% 缩放、侧栏展开、默认自动分页。在数据足够时，2560 × 1440 的案例画廊实测 6 列 × 3 行，1920 × 1080 为 5 列 × 2 行。纯提示词分别为 4 × 4、3 × 3。可用高度、侧栏、缩放和手动分页会影响结果，不要写死卡片数量。

### 真实接口和缓存

- `web/app/middleware/admin-auth.ts` 检查管理员身份。`web/server/api/admin/[...path].ts` 处理同源转发，`web/server/utils/adminSessionRenewal.ts` 续期。写操作沿用 `web/app/composables/useAdminAuth.ts` 的 `mutate`，先取 `/api/admin/auth/csrf`。`useAdminRead.ts` 有 45 秒客户端缓存。遇到保存后数字没变，分别检查读缓存失效、列表刷新和 `admin-shell-counts` 的刷新。
- 本次 Java 变更集中于 `server/src/main/java/com/mayday/frameset/reference/AdminReferenceController.java`。`GET /api/admin/references` 和 `GET /api/admin/references/export` 新增同名可选参数 `facet`，格式为 `组键:值键`。未指定时沿用旧查询。候选项来自 `/api/admin/references/dictionary/{library}/{group}`，实际值以目标库字典为准。

| 图库 | 组键 | 示例查询片段 |
| --- | --- | --- |
| 动作姿势 | `action` | `library=pose&facet=action:side-seated` |
| 服装穿搭 | `style` | `library=costume&facet=style:realistic` |
| 人像颜值 | `hair-length` | `library=portrait&facet=hair-length:long` |

服务端复用 `References.selectedFacets` 与 `server/src/main/resources/mapper/ReferenceMapper.xml` 的 `browseWhere`。列表和导出应同时保留 `library`、`q`、`published` 和 `facet`。选中项导出另加 `ids`。回归测试见 `ControllerValidationMockMvcTest.java`。

## 5. 已验证的范围

| 验证 | 2026-12-12 的结果 |
| --- | --- |
| 前端 | 在独立目录与项目源码核对后，Node 24 下的锁文件安装、`pnpm.cmd typecheck` 和 `pnpm.cmd build` 通过。顺带修正已有的配方图片空值、会话 Promise 清理、收藏空态和限流响应头类型问题。 |
| 后端 | 从 `53a6fc0` 单独取出 `server`，以 JDK 21 执行 `mvn.cmd -B -ntp test`，50 项通过，0 失败、0 错误、0 跳过。另核对 6 组 MyBatis 生成的 SQL，未连接实际 MariaDB。 |
| 浏览器 | Chrome 加载生产构建，使用只读模拟 API。检查两档分辨率、明暗主题、弹窗开闭和返回、上传错误定位与本地预览、参考图选择、筛选参数及导出请求。导出请求在测试中被拦截，未验证实际 ZIP 内容。导入暂停和重试使用模拟响应。 |
| 尚未验证 | 真实登录与会话续期、业务库数量及媒体、实际保存和发布、外部抓取、生图、Google Drive 授权和同步均留待上述 P0/P1。构建有 `css.devSourcemap` 弃用提示，Chrome 对现有 CSP 中的 `http://[::1]:*` 有警告。本次使用 IPv4 回环地址。 |

修改后，在 `web` 目录分别执行 `pnpm.cmd typecheck` 和 `pnpm.cmd build`，在 `server` 目录执行 `.\mvnw.cmd -B -ntp test`。只重跑参考图库控制器测试时可用 `.\mvnw.cmd -B -ntp "-Dtest=ControllerValidationMockMvcTest" test`。若涉及筛选或导出，额外执行 P0 的真实接口检查。

## 6. 随仓库保存的界面截图

这些截图来自实际构建，内容由临时 API 提供。用它们核对布局，统计数字无业务含义。原机的临时预览脚本和完整 34 张截图无需复制到运行环境。

[工作台 1920](admin-redesign-20261212/workbench-1920.jpg) · [案例画廊 2560](admin-redesign-20261212/cases-2560.jpg) · [详情弹窗 1920](admin-redesign-20261212/detail-1920.jpg) · [合成台 1920](admin-redesign-20261212/studio-1920.jpg) · [全局配置 1920](admin-redesign-20261212/settings-1920.jpg)

其他资料可查阅[项目启动说明](../README.md)、[案例导入格式](catalog-import-format.md)、[参考图库导入格式](reference-import-format.md)和[参考字典](reference-dictionary.csv)。
