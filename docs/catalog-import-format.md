# 帧集图库素材交付格式

交付对象为一个 UTF-8 编码的 `manifest.json`。采用本地图片时，另附一个 `images/` 文件夹。采用远程图片时，在清单填写图片原始 HTTPS 直链即可。两页公开案例可以放在同一批。每条案例需要保留原始图文配对和原始来源。

## 可直接交给 Muse 的任务说明

整理两页公开、免费图片案例。逐条保留作品标题、稳定的来源编号或 slug、可核对的来源页面、作者署名、提示词原文和对应图片。登录、付费或访问失败的内容跳过。未找到授权时，远程图片案例的 `rights.license` 和 `rights.evidenceUrl` 可填 `null`，建议管理员确认授权前先存为草稿。

提示词原文按来源原样保存。已有可靠中文翻译可填 `chinese`，未知值用 `null`。创作模型无法确认时也用 `null`。按原顺序保存组图。多张图共用一份提示词时，在案例上填写提示词，各图的 `prompt` 留空。某张图有独立提示词时，在该图片记录里填写完整的 `prompt`。

## 目录和 JSON

```text
manifest.json
images/
  example-01.jpg
  example-02.png
```

下例的地址、提示词和编号仅用于说明格式。

```json
{
  "version": 1,
  "source": {
    "key": "source-name",
    "name": "来源名称"
  },
  "cases": [
    {
      "externalId": "original-case-123",
      "title": "雨后街角",
      "sourceUrl": "https://example.com/cases/original-case-123",
      "author": "原作者署名",
      "rights": {
        "license": "CC BY 4.0",
        "evidenceUrl": "https://example.com/cases/original-case-123#license"
      },
      "category": "portrait",
      "categoryName": "人像摄影",
      "model": { "key": "stable-diffusion", "name": "Stable Diffusion" },
      "tags": [{ "key": "street-photography", "name": "街头摄影" }],
      "prompt": {
        "original": "A rain-soaked street corner at dusk.",
        "language": "en",
        "chinese": null
      },
      "images": [
        {
          "file": "example-01.jpg",
          "width": 1024,
          "height": 1536,
          "alt": "黄昏的雨夜街角",
          "prompt": null
        },
        {
          "file": "example-02.png",
          "width": 1024,
          "height": 1024,
          "alt": "倒映街灯的积水",
          "prompt": {
            "original": "Streetlights reflected in a puddle after rain.",
            "language": "en",
            "chinese": null
          }
        }
      ]
    }
  ]
}
```

- `source.key + externalId` 是去重键。保留同一来源的稳定编号，避免每次导出生成新编号。
- 后台「字典管理」可维护分类和来源的名称与排序，并启用或停用字典项。历史作品保留原关联。清单使用已停用的分类或来源时，须先在字典中重新启用。
- 首次成功导入时会自动登记新来源和分类。来源使用 `source.name`，分类使用可选的 `categoryName`（最多 100 字符），未提供分类名称时使用 `category` 作为名称。已有编码沿用字典里的名称。
- 系统预置 `portrait` 人像摄影、`illustration` 动漫插画、`landscape` 风景、`product` 产品设计、`architecture` 建筑空间、`concept` 概念艺术。
- `category`、`source.key`、`model.key` 和 `tags[].key` 最多 80 字符，使用小写英数字，分段时用单个连字符。语言用 BCP 47 标记，例如 `zh-CN`、`en`、`ja`。
- `sourceUrl`、`rights.evidenceUrl` 使用完整 HTTP 或 HTTPS 地址。授权依据需要能核对图片和提示词的展示范围。
- 每张图填写 `images[].file` 或 `images[].url`，二者选一。每条图文案例至少一张图，按清单顺序全部导入，第一张作为封面。单条案例不限制图片张数，仍须满足文件和请求大小限制。`alt` 用简短文字说明画面，最多 180 字符。
- 本地图片的 `file` 填带 `.jpg`、`.jpeg` 或 `.png` 后缀的文件名，以英文字母或数字开头，其余可用英数字、点、下划线和连字符。上传的文件名须唯一，并与清单精确匹配。本地图片单张最多 6 MiB，包含附件时建议整批小于 55 MiB。
- 图片宽高填写实际像素值，长边最多 8192 像素且总像素不超过 2400 万。清单最多 3 MiB，每批包含 1–1000 条案例，按 `cases` 数组长度计算，同一案例的多张图只计一条。
- `externalId` 最多 150 字符，`title` 最多 180 字符，提示词原文和中文译文各最多 15,000 字符。`author`、`model`、`chinese` 可为 `null`，`tags` 最多 16 个，无数据时填 `[]`。

## 远程图片写法

把本地图片条目里的 `file` 改成 `url`，其他字段照常填写。使用允许嵌入且无需登录的原图地址，作品页写入案例的 `sourceUrl`。全批使用远程图片时只需交付 `manifest.json`。

```json
{
  "url": "https://cdn.example.com/images/original-01.jpg",
  "width": 1024,
  "height": 1536,
  "alt": "黄昏的雨夜街角",
  "prompt": null
}
```

审核时在预览页确认远程图能打开，并核对画面和尺寸。远程图由浏览器读取，帧集只保存地址。卡片右上角的删除按钮会将整个案例及其全部配图从本批清单中移除，点击「撤销移除」可整组恢复。原始文件保持不变。页面默认勾选「导入后立即发布」，取消勾选可存为草稿。

## 导入接口

管理员登录后，以 `multipart/form-data` 提交。JSON 文件的字段名为 `manifest`。有本地图片时，逐个附加到重复字段 `images`。请求携带管理员会话和从 `GET /api/admin/auth/csrf` 取得的 CSRF 令牌。

- `POST /api/admin/imports/preview` 校验图文关联、本地图片实际尺寸、远程地址格式及重复项。
- `POST /api/admin/imports` 提交保留的案例、图片及对应附件。表单字段 `publish=true` 时立即发布新增案例，传 `false` 或省略则存为草稿。重复案例保留原状态。
- `GET /api/admin/imports?page=1&pageSize=10` 分页查看导入记录，返回 `items`、`page`、`pageSize` 和 `total`。

Muse 交付文件即可。帧集管理员审核并发布后，作品进入公开图库。

本地测试使用 `demo` 配置时，单批案例数和清单大小限制相同。
