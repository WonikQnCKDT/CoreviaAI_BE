-- 명세 I05(유입 지연)·I12(경로 마감 초과일)·I14(자체 추가 지연)와 지연 원인 구분을 저장한다.
-- 규칙 버전 PDF01-2부터 채워지며, 이전 스냅샷은 기본값 0 / NO_DELAY로 남는다.
ALTER TABLE task_risk_result ADD COLUMN i05_inbound_delay_workdays INT NOT NULL DEFAULT 0;
ALTER TABLE task_risk_result ADD COLUMN i12_path_overrun_workdays INT NOT NULL DEFAULT 0;
ALTER TABLE task_risk_result ADD COLUMN i14_self_delay_workdays INT NOT NULL DEFAULT 0;
ALTER TABLE task_risk_result ADD COLUMN impact_cause VARCHAR(30) NOT NULL DEFAULT 'NO_DELAY';
ALTER TABLE task_risk_result ADD CONSTRAINT ck_task_risk_result_impact_cause CHECK (impact_cause IN (
    'SELF_DELAY', 'PREDECESSOR_DELAY', 'NO_DELAY'));
