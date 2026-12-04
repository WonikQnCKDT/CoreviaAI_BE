-- 칸반을 이미 사용하는 프로젝트는 기능과 데이터를 유지하면서 WBS를 활성화한다.
INSERT INTO project_features (project_id, feature, created_at, updated_at)
SELECT k.project_id, 'WBS', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM project_features k
WHERE k.feature = 'KANBAN'
  AND NOT EXISTS (
    SELECT 1 FROM project_features w WHERE w.project_id = k.project_id AND w.feature = 'WBS'
  );
