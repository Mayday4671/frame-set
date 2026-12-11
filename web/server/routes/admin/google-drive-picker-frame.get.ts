export default defineEventHandler((event) => {
  setResponseHeader(event, 'content-type', 'text/html; charset=utf-8')
  return '<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><title>Google 云盘文件夹</title></head><body></body></html>'
})
