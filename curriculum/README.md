# 正式教材包

每个 JSON 文件对应一个版本的一册教材。文件名建议包含学科、年级、册次、版本号。仓库目前没有学校确认的正式包。运行 `python3 tools/catalog.py` 会生成 Android 课程地图与 SHA-256 文件。提交源包和生成物，CI 会重新生成并检查差异。

以下结构可保存为草稿。教研人员补全实际教材信息后，通过 `制作中`、`待审校`、`已开放` 表示关卡进度。

```json
{
  "grade": "四年级",
  "subject": "数学",
  "term": "上册",
  "edition": "填写出版社、版次",
  "version": "1.0",
  "source": "填写学校确认的教材目录来源",
  "levels": [{
    "id": "使用包含版次的唯一标识",
    "unit": "填写单元名",
    "point": "填写知识点",
    "objective": "填写学习目标",
    "example": "填写经授权的讲解与例子",
    "status": "制作中",
    "copyright": "待确认",
    "questions": []
  }]
}
```

开放前，关卡与题目的 copyright 均须为“已授权”。每题需要唯一 id、prompt、answer、explanation、source、type、tag、review 和 reviewers。review 为“已双审”，reviewers 记录两位实际审校人。打包校验核对字段，教研与版权负责人留存签核证据。选择题配置 options；填空题设置 type 为“填空”，提供 answer 和可选的 aliases 字符串数组，允许省略 options。

已发布 ID 对应固定的知识点与题意。实质改版时分配新关卡和题目 ID。回滚时恢复上一版本源 JSON，重新生成资源并构建新版 APK。
