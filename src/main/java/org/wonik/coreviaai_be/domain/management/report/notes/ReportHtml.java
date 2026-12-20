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
        return out.append(literal(value.substring(pos))).toString();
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
    private static void tableRow(StringBuilder out,List<String> cells,int columns,String tag){
        out.append("<tr>");
        for(int i=0;i<columns;i++){
            out.append('<').append(tag).append('>').append(i<cells.size()?inline(cells.get(i)):"")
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
        out.append(escape(title)).append("</title><style>body{font:16px/1.65 sans-serif;color:#222;max-width:850px;margin:40px auto;padding:0 24px}h1{font-size:28px}h2,h3{border-bottom:1px solid #ddd;padding-bottom:8px;margin-top:30px}li{margin:5px 0}small{color:#666}p{white-space:pre-wrap}table{border-collapse:collapse;width:100%;margin:12px 0}td,th{border:1px solid #ddd;text-align:left;padding:8px;overflow-wrap:anywhere}th{background:#f4f4f4}</style></head><body><small>CoreviaAI · ");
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
                out.append("<li>").append(inline(line.replaceFirst("^(?:[-*+]|\\d+[.)])\\s+",""))).append("</li>");continue;
            }
            if(line.isEmpty())continue;
            if(row(line)&&i+1<lines.length&&separator(lines[i+1],cells(line).size())){
                var header=cells(line);int width=header.size();
                out.append("<table><thead>");tableRow(out,header,width,"th");out.append("</thead><tbody>");i++;
                while(i+1<lines.length&&row(lines[i+1])&&cells(lines[i+1]).size()==width)
                    tableRow(out,cells(lines[++i]),width,"td");
                out.append("</tbody></table>");continue;
            }
            if(line.startsWith("### "))out.append("<h3>").append(inline(line.substring(4))).append("</h3>");
            else if(line.startsWith("## "))out.append("<h2>").append(inline(line.substring(3))).append("</h2>");
            else if(line.startsWith("# "))out.append("<h2>").append(inline(line.substring(2))).append("</h2>");
            else out.append("<p>").append(inline(line)).append("</p>");
        }
        if(!list.isEmpty())out.append("</").append(list).append('>');
        return out.append("</body></html>").toString();
    }
}
