package com.cappleapple.astralrepository.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** An inscription can either gate normal operation, or display readings, drive a signal or order stock. */
public record RuneProgram(Output output, boolean any, List<Clause> clauses) {
    public static final RuneProgram NONE = new RuneProgram(Output.NORMAL, false, List.of());
    public enum Output {
        NORMAL("Gate", false, false), DISPLAY("Projection", true, false),
        POWER("Signal", false, true), BOTH("Both", true, true), STOCKKEEP("Stock", true, false);
        public final String text;
        public final boolean display, signal;
        Output(String text, boolean display, boolean signal) {
            this.text=text; this.display=display; this.signal=signal;
        }
    }
    public enum Metric {
        STOCK("Stock", "", true), LOCAL("Host", "", true), FILL("Fill", "%", false),
        IN("Added/h", "/h", true), OUT("Used/h", "/h", true), PROGRESS("Progress", "%", false),
        FINISHED("Finished", "", false), STALLED("Stalled", "", false), JOBS("Jobs", "", false),
        MACHINES("Stations", "", false), CLOCK("Day tick", "", false), POWER("Redstone", "", false),
        SIBLING("Peer", "", false);
        public final String text, unit;
        public final boolean resource;
        Metric(String text, String unit, boolean resource) {this.text=text; this.unit=unit; this.resource=resource;}
    }
    public enum Comparison {
        AT_LEAST(">="), BELOW("<"), ABOVE(">"), EXACT("="), AT_MOST("<=");
        public final String text;
        Comparison(String text){this.text=text;}
        public boolean test(long value,long amount){
            return switch(this) {
                case AT_LEAST -> value>=amount;
                case BELOW -> value<amount;
                case ABOVE -> value>amount;
                case EXACT -> value==amount;
                case AT_MOST -> value<=amount;
            };
        }
    }
    public record Clause(Metric metric, int slot, Comparison comparison, long threshold, boolean not) {
        public Clause {
            Objects.requireNonNull(metric);
            Objects.requireNonNull(comparison);
            if (slot<0 || slot>=64 || threshold<0) throw new IllegalArgumentException("Invalid comparison");
        }
        public boolean accepts(long value) {return value>=0 && (not ^ comparison.test(value,threshold));}
    }
    public RuneProgram {
        Objects.requireNonNull(output);
        clauses=List.copyOf(clauses);
        if(clauses.size()>4 || output!=Output.NORMAL && clauses.isEmpty()) throw new IllegalArgumentException("Invalid row count");
    }
    public boolean passive(){return output!=Output.NORMAL;}
    /** Unavailable inputs are never true, even when inverted. */
    public boolean accepts(List<Long> values){
        if(clauses.size()!=values.size())return false;
        if(clauses.isEmpty())return true;
        for(int i=0;i<clauses.size();i++)if(clauses.get(i).accepts(values.get(i))==any)return any;
        return !any;
    }
    public String encode(){
        if(clauses.isEmpty())return "";
        var out=new StringBuilder(output.name()).append(any?"|1":"|0");
        for(var c:clauses)out.append('|').append(c.metric).append(',').append(c.slot).append(',')
            .append(c.comparison).append(',').append(c.threshold).append(c.not?",1":",0");
        return out.toString();
    }
    public static RuneProgram decode(String text){
        if(text.isEmpty())return NONE;
        if(text.length()>256)throw new IllegalArgumentException("Program too long");
        var parts=text.split("\\|",-1);
        if(parts.length<3 || parts.length>6)throw new IllegalArgumentException("Invalid row count");
        var rows=new ArrayList<Clause>();
        for(int i=2;i<parts.length;i++) {
            var row=parts[i].split(",",-1);
            if(row.length!=5)throw new IllegalArgumentException("Invalid row");
            rows.add(new Clause(Metric.valueOf(row[0]),Integer.parseInt(row[1]),Comparison.valueOf(row[2]),Long.parseLong(row[3]),bit(row[4])));
        }
        return new RuneProgram(Output.valueOf(parts[0]),bit(parts[1]),rows);
    }
    private static boolean bit(String s) {
        return switch(s){case "0"->false;case "1"->true;default->throw new IllegalArgumentException("Invalid flag");};
    }
}
