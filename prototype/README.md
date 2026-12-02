# 帧集 · 高保真交互原型
按已确认的 Nuxt 4 / Vue 3 / Tailwind CSS 4 / shadcn-vue（New York 样式，Reka UI）设计实现。当前是原型，数据和管理员操作全部使用明确标记的本地演示数据；不包含 AI 生成、真实采集、后台认证或实际 API。

## 实际 Nuxt 组件版
```powershell
npm install
npm run dev
```
默认 http://127.0.0.1:3000 。正式开发建议使用 pnpm 锁定依赖版本。未连接 API；后续按 docs/01-product-and-architecture.md 对接。基础 UI 为 project-local shadcn-vue 风格组件，使用 Reka UI primitives 和 Tailwind；网络恢复后可按 components.json 通过官方 CLI 添加/对照标准实现，注意不要覆盖本地业务组件。

## 离线布局预览
打开 `offline/index.html`，无需依赖或服务，可测试图库、筛选、详情、收藏和后台模拟流程。它不是 Nuxt 实际组件渲染结果，仅与源码保持同一视觉规范，不能替代正式框架验收。

## 注意
本机 npm 软件包网络不可用，因此 Nuxt 安装、构建和正式截图尚无法验证；离线预览独立可用。原型采用原创矢量演示插图和虚构案例，仅为页面排版占位，非正式图文数据、非实际模型生成结果。

