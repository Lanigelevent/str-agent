# 审阅质量基准（R-20）

本目录预留给 30 份脱敏真实材料（10 docx / 10 xlsx / 5 pptx / 5 PDF/图片/链接）。
当前仓库**未包含真实材料**：材料涉及客户数据，需脱敏后单独提供。

在真实材料到位前，`scripts/review-quality.py` 运行的是
`bench/src/test/.../ReviewQualityBenchTest.kt` 的 30 条**合成**材料评分卡：
clean / 合计不一致 / 隐藏行 / 修订四类，计算 blocker+major precision/recall 与
false blocker。它是规则回归基线，**不冒充真实材料 precision**。

真实材料到位后的约定：

1. 每份材料放 `fixtures/review-quality/materials/`，附 `labels.jsonl`：
   `{"file":"a.docx","expected":["num-total-1-1","table-hidden-rows-1"]}`。
2. 期望只标 blocker/major；minor/info 不计入 precision/recall。
3. 目标：precision ≥80%、number trace recall ≥90%、false blocker = 0。
