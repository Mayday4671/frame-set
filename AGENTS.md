# FrameSet（帧集）代码格式、注释与开发规范

本文件位于项目根目录，用于约束前后端新增功能与重构时的代码格式、注释语言、数据库脚本及提交前验证标准。所有协作开发者与 AI 编程助手（GPT / Codex / Claude / Antigravity 等）在改动代码前**必须**遵循以下规范。

---

## 一、通用文件与基础格式规范

严格遵守项目根目录 [.editorconfig](.editorconfig) 约定：

| 项目 | 规范要求 |
| --- | --- |
| 字符编码 | 统一 `UTF-8`（无 BOM） |
| 换行符 | 统一 `LF`（`\n`），**严禁单文件内混用 CRLF 与 LF** |
| 缩进字符 | 仅使用空格，**严禁 Tab** |
| 缩进宽度 | Java / XML / SQL 使用 **4 空格**；Vue / TS / JS / CSS / YAML / JSON 使用 **2 空格** |
| 行尾与文件尾 | 去除所有行尾多余空格（Markdown 除外）；每个文本文件末尾保留一个空行 |
| 敏感信息 | **严禁提交** `.env`、真实 API Key、数据库密码、OAuth Secret、Cookie 或生产数据转储 |

---

## 二、注释总则（强约束）

1. **统一使用简体中文**：
   - Java 类/方法/行内注释、Vue/TS 文件头与函数注释、CSS 模块分区注释、SQL 表级与字段级 `COMMENT`，**一律使用简体中文**。
   - **禁止**在业务代码中编写整句英文注释（如 `// Serialize saves...`、`// Keep both control points...`）。
   - 例外：第三方开源组件保留的版权/来源声明（如 `Adapted from ... See LICENSE`）、专有技术缩写（`CSRF`、`CSP`、`SSRF`、`CIDR`、`JWT` 等）可保留英文。
2. **注释写“意图与边界”，不写废话**：
   - 说明“职责是什么、为什么这样实现、有哪些并发/安全/兜底边界”，避免逐行翻译代码字面意思。
   - 修改业务逻辑时同步更新对应注释，防止注释过期误导后续开发。

---

## 三、后端规范（Java 21 / Spring Boot 3.5 / MyBatis-Plus）

目录位置：`server/src/main/java/com/mayday/frameset/`

### 1. 注释要求
- **类 / 接口 / record / enum**：所有非测试主代码类型**必须**具备类级中文 Javadoc（`/** ... */`），简明说明该类的业务职责与作用边界。
- **方法注释**：
  - Controller 公开接口方法、Service 核心业务方法须有中文 Javadoc。
  - 含事务锁定、并发控制、SSRF/鉴权校验、代理路由、异常降级兜底的逻辑，必须在关键分支旁补充中文行内注释说明原因。
- **Mapper 接口**：至少保留一句类级中文 Javadoc，说明对应业务表与查询职责。

### 2. 格式与导入
- **严禁通配符导包**：禁止 `import xxx.*;`，必须显式列出导入类；提交前清理所有未使用的 `import`。
- **缩进与排版**：4 空格缩进；单一方法或类职责过大（单文件超过 500 行时）应优先按子职责拆分，避免继续向巨石类堆砌代码。
- **MyBatis XML**：SQL 关键字大写或保持同文件一致风格，4 空格缩进，优先使用参数绑定 `#{}`，禁止直接拼接不可信用户输入 `${}`。

### 3. 接口、安全与错误处理
- 返回给前端的业务错误提示（`ResponseStatusException` 等）统一使用**简洁、可操作的中文**。
- 严禁将密钥、Authorization 头、Cookie、内部敏感路径或未脱敏的上游原始响应写入日志或返回给前端。
- 访问外部 URL 时必须做协议/内网地址（SSRF）校验；需经由代理访问官方服务时兼容系统代理（`-Djava.net.useSystemProxies=true`）。

---

## 四、前端规范（Nuxt 4 / Vue 3 / TypeScript / Tailwind CSS 4）

目录位置：`web/`

### 1. 注释要求
- **文件与组件头注释**：新建或重构的页面（`pages/`）、业务组件（`components/`，≥ 30 行）、组合式函数（`composables/`）、工具模块（`utils/`）和服务端代理（`server/api/`），必须在文件顶部或 `<script setup>` 顶部编写简明中文职责注释。
- **关键逻辑注释**：复杂状态流转、DOM 尺寸测算、缓存失效策略、表单校验/上传限制、错误翻译正则及安全策略须附中文注释；模板中结构分区可使用简短中文 HTML 注释 `<!-- ... -->`。

### 2. 代码风格与类型
- 统一使用 `<script setup lang="ts">` 与显式 TypeScript 类型，**禁止随意使用 `any`**，避免 `@ts-ignore`。
- 2 空格缩进；遵循现有无分号、单引号风格（与周边文件保持一致）。
- **严禁遗留调试输出**：提交前清除所有 `console.log` / `console.debug`（仅在确实需要记录异常的场景按现有模式处理）。
- 避免将单组件无限膨胀（超过 500 行时优先将弹窗、表单区块或纯逻辑拆分为子组件 / composable / util）。

### 3. UI 架构与交互约定
- 沿用项目现有技术栈（Nuxt 4 + Vue 3 + Tailwind CSS 4 + 仓库内 shadcn-vue / Reka UI / Lucide），**不引入第二套后台或 UI 框架**。
- **管理后台布局**：模块定位由侧栏与顶栏面包屑表达，内容区不重复大标题；详情、新增、编辑优先采用居中弹窗并保留列表筛选与分页上下文，长内容在弹窗内部滚动；列表画廊自适应 1080p / 1440p 视口，不写死卡片数量。
- **错误与状态反馈**：操作提示统一走 Reka UI Toast（`useToastManager()`），避免在紧凑表单内插入大块行内报错撑出滚动条。
- **鉴权与缓存**：后台写操作统一复用 `useAdminAuth().mutate`（自动处理 CSRF）；写入后注意刷新受影响的 `useAdminRead` 缓存与 `admin-shell-counts`。
- **共享组件验证**：只检查本次改动影响的入口和行为。若仅修改后台专用逻辑，只验证后台对应功能。若改动同时影响前后台，在两个入口分别验证该行为即可。

---

## 五、数据库与 SQL 规范（MariaDB 11.8 / Flyway）

目录位置：`server/src/main/resources/db/migration/` 与 `scripts/`

1. **命名与字符集**：
   - 业务表统一使用 `tbl_<域>_<实体>` 命名规范（如 `tbl_sys_*`、`tbl_dict_*`、`tbl_case_*`、`tbl_ref_*`、`tbl_user_*`、`tbl_ai_niang_*`、`tbl_studio_*`）。
   - 统一 `ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci`，4 空格缩进。
2. **表与字段注释（强约束）**：
   - **每张新建表及每一个字段必须包含中文 `COMMENT`**（表末写 `COMMENT = '...'`，每列写 `COMMENT '...'`），不得遗漏。
3. **Flyway 迁移不可变原则**：
   - **禁止直接修改**已提交并应用过的历史迁移脚本（`V1`、`V2`、`V3`、`V4` 等），否则会导致存量数据库启动时报 Flyway checksum 校验失败。
   - 新增表、字段、索引或补写注释，必须创建新的高版本脚本 `V<N>__<snake_case_description>.sql`。
   - 新增结构或默认数据后，须同步更新手工初始化脚本 [scripts/01_schema.sql](scripts/01_schema.sql)（及涉及默认数据时同步 [scripts/02_default_data.sql](scripts/02_default_data.sql)），确保空库手工初始化与 Flyway 最终状态完全一致。

---

## 六、按改动范围验证

**只验证本次修改或新增的功能。** 选择能覆盖预期行为的最小范围，验证通过即结束。提交或推送代码不扩大验证范围。

- **后端**：优先指定相关测试方法，必要时运行对应测试类。没有现成用例时，针对本次改动补充用例或做最小复现。
- **前端**：只检查受影响的页面、交互和状态。样式调整只核对相关布局和尺寸。
- **纯文档**：只核对修改内容、格式和相关引用，不运行应用测试或构建。
- **全量检查**：仅在用户明确要求时执行全量测试、全项目类型检查或完整构建。若局部验证仍有未覆盖的风险，说明具体影响，不自行扩大范围。

在项目根目录使用 Windows PowerShell 5.1 指定测试方法，例如：

```powershell
Push-Location server
try {
  .\mvnw.cmd -B -ntp "-Dtest=PromptOptimizeServiceTest#returnsCaseTitleAndStandalonePromptFromOneVisionRequest" test
} finally {
  Pop-Location
}
```

### 提交前自检（仅核对本次改动涉及的项目）
- [ ] 新增/修改的代码文件均为纯 `LF`（无混用 CRLF/LF）、无 Tab、无行尾空格、末尾有换行
- [ ] 新增 Java 类/接口均有类级中文 Javadoc，无通配符 `import ...*;`，无英文业务注释
- [ ] 新增 Vue/TS 核心文件均有顶部中文职责注释，无英文业务注释，无遗留 `console.log`
- [ ] 新增 SQL 迁移文件全部包含表级与字段级中文 `COMMENT`，未篡改历史已执行迁移，且已同步 `scripts/01_schema.sql`
- [ ] `git status` 无意外暂存的 `.env`、密钥、压缩包或临时测试文件
- [ ] Commit 信息遵循 Conventional Commits：`feat(<scope>): ...` / `fix(<scope>): ...` / `chore(<scope>): ...` / `docs(<scope>): ...`
