package org.wonik.coreviaai_be.domain.management.report.notes;

import java.util.*;
import java.util.regex.*;

/** Restricted Markdown renderer. User-controlled text is never inserted as HTML. */
final class ReportHtml {
    private ReportHtml() {}
    static String escape(String value){
        return value.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");
    }

    private static final Pattern INLINE=Pattern.compile("\\\\([\\\\*_`\\[\\]\\|])|`([^`]+)`|\\*\\*([^*]+)\\*\\*|\\*([^*]+)\\*");
    private static String literal(String value){
        // Decode the exact entities used by ReportEvidence.plain, then escape once.
        return escape(value.replace("&lt;","<").replace("&gt;",">").replace("&amp;","&"));
    }
    private static String inline(String value){
        var m=INLINE.matcher(value);
        var out=new StringBuilder();
        int pos=0;
        while(m.find()){
            out.append(literal(value.substring(pos,m.start())));
            if(m.group(1)!=null)out.append(literal(m.group(1)));
            else if(m.group(2)!=null)out.append("<code>").append(literal(m.group(2))).append("</code>");
            else if(m.group(3)!=null)out.append("<strong>").append(literal(m.group(3))).append("</strong>");
            else out.append("<em>").append(literal(m.group(4))).append("</em>");
            pos=m.end();
        }
        return out.append(literal(value.substring(pos))).toString().replaceAll("(〔자료 [0-9]+(?:, 자료 [0-9]+)*〕)", "<span class=\"source-ref\">$1</span>");
    }

    private static List<String> cells(String line){
        String s=line.strip();
        if(s.startsWith("|"))s=s.substring(1);
        if(s.endsWith("|")&&!s.endsWith("\\|"))s=s.substring(0,s.length()-1);
        return Arrays.stream(s.split("(?<!\\\\)\\|",-1)).map(String::strip).toList();
    }
    private static boolean row(String line){return line.strip().startsWith("|");}
    private static boolean separator(String line,int columns){
        var c=cells(line);
        return row(line)&&c.size()==columns&&c.stream().allMatch(v->v.matches(":?-{3,}:?"));
    }
    private static void tableRow(StringBuilder out,List<String> cells,int columns,String tag,Set<Integer> compact){
        out.append("<tr>");
        for(int i=0;i<columns;i++){
            out.append('<').append(tag).append(compact.contains(i)?" class=\"compact\"":"").append('>').append(i<cells.size()?inline(cells.get(i)):"")
                .append("</").append(tag).append('>');
        }
        out.append("</tr>");
    }
    static String render(String title,String markdown,String tag){
        String label=switch(tag){
            case "PROGRESS_REPORT" -> "진행보고서";
            case "WEEKLY_REPORT" -> "주간보고서";
            case "MEETING" -> "회의록";
            default -> tag;
        };
        StringBuilder out=new StringBuilder("<!doctype html><html lang=\"ko\"><head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>");
        out.append(escape(title)).append("</title><style>*{box-sizing:border-box}body{font:15px/1.75 system-ui,\"Malgun Gothic\",sans-serif;color:#20252b;max-width:1040px;margin:36px auto;padding:0 28px}h1{font-size:31px;line-height:1.35;margin:12px 0 28px;padding-bottom:16px;border-bottom:2px solid #26313a}h2{font-size:23px;border-bottom:1px solid #ddd;padding-bottom:9px;margin:36px 0 16px}h4{font-size:16px;margin:22px 0 8px;color:#26313a}h3{font-size:17px;margin:23px 0 9px;background:#f2f4f6;padding:8px 12px;border-left:3px solid #5e6c78}ul,ol{padding-left:26px;margin:8px 0 20px}li{margin:5px 0;overflow-wrap:anywhere}li strong{color:#26313a}li ul{margin:4px 0 8px;padding-left:22px} .source-ref{font-size:0.82em;color:#65717b;white-space:nowrap}small{color:#666}p{white-space:pre-wrap;margin:9px 0 14px;overflow-wrap:anywhere}.table-wrap{width:100%;overflow-x:auto;margin:12px 0 20px}table{border-collapse:collapse;width:100%;table-layout:fixed}td,th{border:1px solid #ddd;text-align:left;vertical-align:top;padding:9px 11px;word-break:keep-all;overflow-wrap:break-word}th{background:#f4f4f4;font-weight:650}td.compact,th.compact{white-space:nowrap;overflow-wrap:normal;word-break:normal;text-align:center}table.wide{min-width:1100px}table.wide td,table.wide th{font-size:14px;padding:7px}table.wide td.compact,table.wide th.compact{white-space:normal;overflow-wrap:break-word}table.normal{min-width:480px}table.recorded col:first-child{width:42%}table.recorded col:nth-child(2){width:36%}table.recorded col:nth-child(3){width:22%}table.recorded.two col:first-child{width:60%}table.recorded.two col:nth-child(2){width:40%}table.progress{min-width:660px}table.progress col:nth-child(1){width:52%}table.progress col:nth-child(2){width:14%}table.progress col:nth-child(3){width:15%}table.progress col:nth-child(4){width:19%}table.action col:nth-child(1){width:58%}table.action col:nth-child(2){width:23%}table.action col:nth-child(3){width:19%}table.issue col:nth-child(1){width:48%}table.issue col:nth-child(2){width:26%}table.issue col:nth-child(3){width:26%}@media(max-width:620px){body{padding:0 16px;margin:22px auto}h1{font-size:25px}h2{font-size:21px}}@media print{body{max-width:none;margin:0;padding:0;font-size:11pt}.table-wrap{overflow:visible}table.normal,table.progress,table.wide{min-width:0}h2,h3{break-after:avoid}tr{break-inside:avoid}thead{display:table-header-group}}</style></head><body><small>CoreviaAI · ");
        out.append(escape(label)).append("</small><h1>").append(escape(title)).append("</h1>");
        String list="";
        String[] lines=markdown.split("\\R",-1);
        for(int i=0;i<lines.length;i++){
            String line=lines[i].strip();
            String nextList=line.matches("^[-*+]\\s+.*")?"ul":line.matches("^\\d+[.)]\\s+.*")?"ol":"";
            if(!list.equals(nextList)){
                if(!list.isEmpty())out.append("</").append(list).append('>');
                if(!nextList.isEmpty())out.append('<').append(nextList).append('>');
                list=nextList;
            }
            if(!list.isEmpty()){
                out.append("<li>").append(inline(line.replaceFirst("^(?:[-*+]|\\d+[.)])\\s+","")));
                if(i+1<lines.length&&lines[i+1].startsWith("  - ")){
                    out.append("<ul>");
                    while(i+1<lines.length&&lines[i+1].startsWith("  - "))
                        out.append("<li>").append(inline(lines[++i].substring(4))).append("</li>");
                    out.append("</ul>");
                }
                out.append("</li>");continue;
            }
            if(line.isEmpty())continue;
            if(row(line)&&i+1<lines.length&&separator(lines[i+1],cells(line).size())){
                var header=cells(line);int width=header.size();
                String type=header.size()>=2&&header.get(1).equals("기록된 진척률")?(width==2?"normal recorded two":"normal recorded"):width>=6?"wide":header.equals(List.of("업무","진척률","상태","비고"))?"normal progress":
                    width==3&&header.get(2).equals("기한")?"normal action":
                    header.equals(List.of("내용","영향","대응"))?"normal issue":"normal";
                Set<Integer> compact=new HashSet<>();
                for(int c=0;c<header.size();c++)if(Set.of("진척률","상태","기한","부하율","판정").contains(header.get(c)))compact.add(c);
                out.append("<div class=\"table-wrap\"><table class=\"").append(type).append("\"><colgroup>");
                for(int c=0;c<width;c++)out.append("<col>");
                out.append("</colgroup><thead>");tableRow(out,header,width,"th",compact);out.append("</thead><tbody>");i++;
                while(i+1<lines.length&&row(lines[i+1])&&cells(lines[i+1]).size()==width)
                    tableRow(out,cells(lines[++i]),width,"td",compact);
                out.append("</tbody></table></div>");continue;
            }
            if(line.startsWith("#### "))out.append("<h4>").append(inline(line.substring(5))).append("</h4>");
            else if(line.startsWith("### "))out.append("<h3>").append(inline(line.substring(4))).append("</h3>");
            else if(line.startsWith("## "))out.append("<h2>").append(inline(line.substring(3))).append("</h2>");
            else if(line.startsWith("# "))out.append("<h2>").append(inline(line.substring(2))).append("</h2>");
            else out.append("<p>").append(inline(line)).append("</p>");
        }
        if(!list.isEmpty())out.append("</").append(list).append('>');
        return out.append("</body></html>").toString();
    }
}
