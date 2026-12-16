package org.wonik.aiserver.rag.api;

/**
 * 검색 조각(document_chunks)이 어디서 온 글인지 나타낸다(ERD 09. 지식, source_type).
 * DB에는 이 이름 그대로 저장한다(VARCHAR(30)).
 * KB와 개인 노트(NOTE)를 색인하고, 나머지는 포함 범위가 정해지면 같은 계약으로 연결한다.
 */
public enum AiChunkSourceType {

	/** 지식 허브의 승인·공개된 노트 버전. sourceId는 지식 허브 등록 ID다 */
	KB,

	/** 소유자의 개인 노트. sourceId는 notes.id다. 프로젝트 폴더·회사 노트는 넣지 않는다 */
	NOTE,

	/** 지식사전 용어(후속) */
	GLOSSARY,

	/** 회의록(후속) */
	MEETING,

	/** 게시글(후속) */
	POST
}

