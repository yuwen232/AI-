# PostgreSQL 数据模型

`migrations/001_aigc_generation_jobs.up.sql` 是 AIGC 任务的首版数据模型；`002_seedance_provider_fields.up.sql` 增加提示词包、供应商类型、请求追踪编号和用量字段。迁移必须按编号顺序执行，回滚时按相反顺序执行对应的 `.down.sql`。

当前本地 Mock 服务使用内存存储，便于在没有数据库和真实生视频供应商时完成前后端联调。接入测试环境时，应以 repository 接口替换 `MemoryStore`，并执行该迁移；不要让 Android 直接访问数据库。
