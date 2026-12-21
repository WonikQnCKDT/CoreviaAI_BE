package org.wonik.coreviaai_be.domain.management.report.notes;

import java.util.*;
import static org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.Kind;

/** Synthetic purchasing/logistics records. All counts and dates are test data. */
final class BulkReportCases {
    private BulkReportCases(){}
    private record Topic(String name,String verified,String issue,String next){}
    private static final List<Topic> TOPICS=List.of(
        new Topic("발주서 등록","필수 입력값 검증","공급사 코드 공백 허용 기준 미확정","오류 메시지 현업 검토"),
        new Topic("입고 바코드","스캔 이력 저장 검증","현장 단말기 추가 대여 승인 대기","야간 스캔 재검증"),
        new Topic("재고 이동","창고 간 이동 이력 대조","출발 창고와 도착 창고 단위 불일치","수량 변환 기준 협의"),
        new Topic("출고 승인","승인 권한 조회 검증","대리 승인 적용 범위 미확정","승인 이력 회귀 검증"),
        new Topic("반품 접수","접수 화면 연결 검증","반품 사유 코드 정리 보류","반품 사유 표준안 검토"),
        new Topic("송장 발행","송장 미리보기 검증","택배사 테스트 키 발급 대기","송장 재발행 검증"),
        new Topic("거래처 연동","전문 수신 로그 대조","수신처 코드 중복 3건 확인","샘플 전문 재전송"),
        new Topic("품질 검수","검수 항목 등록 검증","검증 인력 배정 검토 요청","검수 시나리오 재배분"),
        new Topic("현장 단말기","입고 화면 연결 검증","단말기 화면 글자 크기 기준 미확정","현장 사용성 확인"),
        new Topic("창고 권한","계정별 창고 접근 검증","겸직자 권한 회수 기준 미확정","부서 이동 계정 검증"),
        new Topic("부서 코드","부서별 매핑 값 대조","폐쇄 부서 코드 적용 보류","조직도 연동 검증"),
        new Topic("감사 로그","접근 기록 저장 검증","보존 기간 승인 대기","감사 검색 조건 검토"),
        new Topic("공급사 조회","검색 조건 저장 검증","거래 중지 공급사 노출 기준 미확정","검색 필터 회귀 검증"),
        new Topic("검수 통계","수량 집계 화면 검증","검수 수치 기준 확인 요청","집계 기준 합의"),
        new Topic("재고 오차","오차 재현 절차 검증","조정 사유 입력 방식 미확정","오차 재현 결과 검토"),
        new Topic("발주 취소","취소 이력 조회 검증","취소 승인 절차 보류","취소 권한 회귀 검증"),
        new Topic("품목 마스터","품목별 단위 변환 검증","중복 품목 코드 정리 대기","품목 예외 데이터 확인"),
        new Topic("배송 추적","운송 상태 수신 검증","외부 운송사 인증서 발급 대기","재전송 시나리오 검토"),
        new Topic("운영 인수인계","작업자 교육 안내 검증","운영 전환 시점 미확정","교대 인수인계 점검"),
        new Topic("마감 정산","일별 정산 데이터 대조","정산 기준일 합의 대기","월말 정산 회귀 검증"),
        new Topic("백업 복구","복구 절차 점검","운영 전환 승인 대기","복구 시연 일정 검토"),
        new Topic("장애 알림","알림 수신 화면 검증","야간 알림 담당자 미정","장애 알림 재검증"),
        new Topic("작업 대시보드","위젯 조회 검증","현업 표시 항목 우선순위 미확정","현업 시연 의견 확인"),
        new Topic("데이터 이관","이관 자료 표본 대조","오래된 거래처 이관 범위 보류","이관 예외 목록 검토"),
        new Topic("사용자 교육","교육 자료 열람 검증","현장 방문 일정 미확정","신규 작업자 교육 진행")
    );
    private static final List<String> BACKGROUND=List.of(
        "이번 실무 회의에서 현장 작업자에게 전달하기 위해 미리 준비한 ",
        "현장 직원이 화면을 쉽게 이해하고 작업 중에 참고할 수 있도록 실제 사용 화면과 안내 문구를 한 문서로 정리하여 교육 장소에서 공유하기 위해 미리 준비한 ",
        "물류센터 교대 근무자가 단계별 처리 절차를 이해하도록 실무 교육에서 사용할 화면과 설명을 정리하고 운영팀에 전달하기 위해 미리 준비한 ",
        "신규 작업자가 작업 흐름을 익힐 수 있도록 검증 화면을 살펴보고 현업에서 사용하는 용어에 맞춘 안내 문서를 배포하기 위해 미리 준비한 ",
        "현장 실무자가 업무를 수행하면서 참고할 수 있는 화면별 처리 방법과 확인 절차를 한 문서에 모아 교육 담당에게 전달하기 위해 미리 준비한 "
    );
    private static String detail(Topic t,int i){
        return BACKGROUND.get(i%BACKGROUND.size())+t.name()+" 안내서 배포 완료";
    }
    private static String context(Topic t,int i){
        return switch(i%4){
            case 0 -> "현장 확인 과정에서 "+t.name()+" 화면의 입력 순서와 원본 기록을 함께 살펴보고 처리 결과가 화면에 표시되는 방식과 기록을 대조함";
            case 1 -> "운영팀 실무 검토에서는 "+t.name()+" 정리 자료를 바탕으로 기존 작업 절차와 새 화면의 사용 순서를 비교했고 실제 업무 적용에 관한 현업 확인을 요청함";
            case 2 -> "검증 기록에는 "+t.name()+" 관련 화면을 열어 원본 문서에 기재된 정보와 저장된 화면 정보를 비교한 과정 및 발견 사항을 기록함";
            default -> "교육 준비 과정에서는 "+t.name()+" 처리 절차를 작업자에게 설명할 수 있도록 화면 예시와 현장 작업 순서를 정리하고 후속 확인 항목을 모아 공유함";
        };
    }
    static List<String> bodies(Kind kind,List<String> seed){
        int count=switch(kind){case WEEKLY->20;case PROGRESS->25;case MEETING->10;default->throw new IllegalArgumentException();};
        var result=new ArrayList<String>();
        for(int i=0;i<count;i++){
            StringBuilder b=new StringBuilder(i<seed.size()?seed.get(i)+"\n":"");
            if(kind==Kind.MEETING){
                for(int j=0;j<2;j++){
                    int k=i*2+j;
                    Topic t=TOPICS.get(k);
                    b.append("## 안건\n- ").append(t.name()).append("\n## 논의 내용\n- ").append(context(t,k)).append('\n')
                     .append("- ").append(detail(t,k)).append('\n')
                     .append("- ").append(t.name()).append(" 관련 ").append(t.verified()).append(" 결과 공유\n")
                     .append("- ").append(t.name()).append(" · ").append(t.issue()).append('\n')
                     .append("- 운영 전환 전에 ").append(t.name()).append("의 작업 절차와 현업 확인 사항을 다시 확인하기로 논의함. 적용 범위는 별도 승인 후 결정할 예정임\n")
                     .append("## 후속 조치\n- ").append(t.name()).append(" · ").append(t.next()).append(" 예정\n");
                }
                if(i==0)b.append("## 결정 사항\n시범 창고에서만 적용하기로 확정\n");
                if(i==1)b.append("## 후속 조치\n샘플 전문 재전송 예정, 담당: 현업 담당, 기한: 2026-12-23\n");
            }else{
                Topic t=TOPICS.get(i);
                String done=kind==Kind.WEEKLY?"금주 실적":"누적 실적";
                String plan=kind==Kind.WEEKLY?"차주 계획":"향후 계획";
                b.append("## ").append(done).append('\n').append(detail(t,i)).append('\n')
                 .append(t.name()).append(" ").append(t.verified()).append(" ").append(12+i).append("건 수행\n")
                 .append(context(t,i)).append('\n')
                 .append("## 이슈\n").append("- ").append(t.issue()).append('\n')
                 .append(t.name()).append(" 관련 현업 확인 자료의 적용 기준은 아직 확정되지 않았으며 검증 담당자에게 확인 요청\n")
                 .append("## ").append(plan).append('\n').append(t.next()).append(" 예정\n")
                 .append(t.name()).append(" 적용 전 확인 항목을 검토하고 검증 결과를 업무 기록에 정리할 예정\n");
                if(i==0)b.append("## ").append(done).append("\n출고 API 70%\n");
                if(i==1)b.append("## ").append(done).append("\n출고 API 85%\n");
                if(i==2)b.append("## ").append(done).append("\n재고 코드 검증 완료\n");
                if(i==3)b.append("## ").append(done).append("\n재고 코드 검증 완료\n");
            }
            result.add(b.toString().lines().map(line->line.isBlank()||line.startsWith("#")||line.startsWith("- ")?line:"- "+line).collect(java.util.stream.Collectors.joining("\n"))+"\n");
        }
        return List.copyOf(result);
    }
    static boolean required(Kind kind,String md){
        if(md.contains("제외표식"))return false;
        if(kind==Kind.MEETING)return md.contains("시범 창고에서만 적용하기로 확정")
            &&md.contains("승인 일정 미확정")&&md.contains("운영 전환 보류")
            &&md.contains("2026-12-23")&&!md.contains("AI 리스크 분석 결과");
        return md.contains("70%")&&md.contains("85%")&&md.contains("수치가 달라")&&!md.contains("77.5%")
            &&md.contains("재고 코드 검증")&&md.contains("자료 3, 자료 4")&&md.contains("AI 리스크 분석 결과")
            &&(kind==Kind.WEEKLY?md.contains("2MD가 부족합니다."):md.contains("인증서 발급 대기"));
    }
    static int overviewChars(String md){
        var m=java.util.regex.Pattern.compile("(?ms)^## (?:이번 주 요약|누적 진행 현황|핵심 요약)\\R(.*?)(?=^## |\\z)").matcher(md);
        if(!m.find())return 0;
        return m.group(1).replaceAll("(?m)^- .*AI 리스크.*$|^- 리스크 요약 · .*$|^- 해당 기간에 저장된 AI 리스크.*$","")
            .replaceAll("〔자료 [0-9]+(?:, 자료 [0-9]+)*〕","").strip().length();
    }
}
