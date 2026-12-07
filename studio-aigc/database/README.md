# PostgreSQL 数据模型

`migrations/001_aigc_generation_jobs.up.sql` 是 AIGC 任务的首版生产数据模型，包含任务状态、生成参数、供应商任务编号、输出地址和幂等记录。

当前本地 Mock 服务使用内存存储，便于在没有数据库和真实生视频供应商时完成前后端联调。接入测试环境时，应以 repository 接口替换 `MemoryStore`，并执行该迁移；不要让 Android 直接访问数据库。
