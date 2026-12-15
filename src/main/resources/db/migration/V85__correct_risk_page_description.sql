-- 기존 DB에 저장된 리스크 페이지 설명을 현재 FE 기본 문구와 맞춘다.
UPDATE i18n_labels
SET text_ko = '매일 규칙으로 계산한 일정 지연·인력 편중과 대응 제안을 봅니다. AI 제안은 PM이 승인해야 반영됩니다.',
    updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'risk.overload.pageDescription';
