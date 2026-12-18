-- 파일 즐겨찾기(SCRUM-207, Confluence 08·06-4 API/ERD). 사람마다 따로 갖는 표시라 공간별 테이블 2개를 둔다.
--   file_favorites: 프로젝트 파일(files) 즐겨찾기. 권한은 DB가 아니라 API의 파일 조회 판정(공개 범위 → 멤버 → FILE 기능)으로 막는다.
--   user_file_favorites: 개인 파일(user_files) 즐겨찾기. (file_id, user_id) → user_files(id, owner_user_id) 복합 FK라
--                        본인 파일에만 걸 수 있다. 이를 위해 user_files에 UK(id, owner_user_id)를 추가한다.
-- PK(user_id, file_id)라 같은 파일을 두 번 넣지 않는다(PUT 멱등). 파일 FK는 ON DELETE CASCADE지만 파일은 소프트 삭제하므로
-- 평소에는 동작하지 않는다. 삭제된 파일은 목록 조회에서 빠지므로 즐겨찾기에도 보이지 않는다.
-- 기존 테이블은 user_files에 UK 하나만 더한다(expand). 되돌릴 때는 두 테이블과 UK를 지우는 새 버전을 추가한다(roll-forward).

ALTER TABLE user_files ADD CONSTRAINT uk_user_files_id_owner_user_id UNIQUE (id, owner_user_id);

CREATE TABLE file_favorites (
    user_id     BIGINT                      NOT NULL,
    file_id     BIGINT                      NOT NULL,
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_file_favorites PRIMARY KEY (user_id, file_id),
    CONSTRAINT fk_file_favorites_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_file_favorites_file FOREIGN KEY (file_id) REFERENCES files (id) ON DELETE CASCADE
);

-- 파일 쪽 FK 확인(CASCADE·부모 삭제)용. 목록 조인은 PK(user_id, file_id)를 쓴다.
CREATE INDEX idx_file_favorites_file_id ON file_favorites (file_id);

CREATE TABLE user_file_favorites (
    user_id     BIGINT                      NOT NULL,
    file_id     BIGINT                      NOT NULL,
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_user_file_favorites PRIMARY KEY (user_id, file_id),
    CONSTRAINT fk_user_file_favorites_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_user_file_favorites_file FOREIGN KEY (file_id, user_id)
        REFERENCES user_files (id, owner_user_id) ON DELETE CASCADE
);

CREATE INDEX idx_user_file_favorites_file_id ON user_file_favorites (file_id, user_id);
