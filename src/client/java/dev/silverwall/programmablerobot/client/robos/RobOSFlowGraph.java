package dev.silverwall.programmablerobot.client.robos;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Serializable visual program graph used by the RobOS Flow editor. */
final class RobOSFlowGraph {
    static final int NODE_WIDTH = 154;
    static final int NODE_HEIGHT = 74;
    private static final int MAX_NODES = 48;

    static final class Node {
        final String id;
        final String type;
        int x;
        int y;
        String value;
        String nextId;
        Node(String id, String type, int x, int y, String value, String nextId) {
            this.id=id; this.type=type; this.x=x; this.y=y;
            this.value=value == null ? "" : value; this.nextId=nextId;
        }
    }

    private final List<Node> nodes = new ArrayList<>();
    private int nextId = 1;

    static RobOSFlowGraph createDefault() {
        RobOSFlowGraph graph=new RobOSFlowGraph();
        graph.nodes.add(new Node("node-1","START",72,72,"Program starts",null));
        graph.nextId=2;
        return graph;
    }

    static RobOSFlowGraph parse(String source) {
        if(source==null || source.isBlank()) return createDefault();
        RobOSFlowGraph graph=new RobOSFlowGraph();
        for(String line:source.split("\\R")) {
            if(!line.startsWith("NODE|") || graph.nodes.size()>=MAX_NODES) continue;
            String[] p=line.split("\\|",-1);
            if(p.length<7 || !allowed(p[2])) continue;
            try {
                String id=p[1];
                int x=Math.max(0,Math.min(4096,Integer.parseInt(p[3])));
                int y=Math.max(0,Math.min(4096,Integer.parseInt(p[4])));
                String value=new String(Base64.getUrlDecoder().decode(p[5]),StandardCharsets.UTF_8);
                String next=p[6].isBlank()?null:p[6];
                if(id.isBlank() || graph.find(id)!=null) continue;
                graph.nodes.add(new Node(id,p[2],x,y,value,next));
                if(id.startsWith("node-")) {
                    try { graph.nextId=Math.max(graph.nextId,Integer.parseInt(id.substring(5))+1); }
                    catch(NumberFormatException ignored) { }
                }
            } catch(RuntimeException ignored) { }
        }
        if(graph.nodes.stream().noneMatch(n->n.type.equals("START"))) {
            graph.nodes.add(0,new Node("node-"+graph.nextId++,"START",18,22,"Program starts",null));
        }
        graph.removeInvalidLinks();
        return graph;
    }

    List<Node> nodes(){ return List.copyOf(nodes); }
    Node find(String id){
        if(id==null) return null;
        for(Node n:nodes) if(n.id.equals(id)) return n;
        return null;
    }
    Node nodeAt(int x,int y){
        for(int i=nodes.size()-1;i>=0;i--){
            Node n=nodes.get(i);
            if(x>=n.x && x<n.x+NODE_WIDTH && y>=n.y && y<n.y+NODE_HEIGHT) return n;
        }
        return null;
    }
    Node addNode(String type,int x,int y){
        String safe=allowed(type) && !type.equals("START")?type:"MOVE";
        if(nodes.size()>=MAX_NODES) return nodes.get(nodes.size()-1);
        Node n=new Node("node-"+nextId++,safe,Math.max(0,x),Math.max(0,y),defaultValue(safe),null);
        nodes.add(n); return n;
    }
    boolean connect(String sourceId,String targetId){
        Node source=find(sourceId), target=find(targetId);
        if(source==null || target==null || source==target || target.type.equals("START")) return false;
        Node cursor=target; Set<String> seen=new HashSet<>();
        while(cursor!=null && seen.add(cursor.id)){
            if(cursor.id.equals(sourceId)) return false;
            cursor=find(cursor.nextId);
        }
        for(Node n:nodes) if(n!=source && targetId.equals(n.nextId)) n.nextId=null;
        source.nextId=targetId; return true;
    }
    boolean remove(String id){
        Node n=find(id);
        if(n==null || n.type.equals("START")) return false;
        nodes.remove(n);
        for(Node other:nodes) if(id.equals(other.nextId)) other.nextId=null;
        return true;
    }
    void cycleValue(String id){
        Node n=find(id); if(n==null) return;
        switch(n.type){
            case "MOVE" -> n.value=switch(n.value){
                case "forward"->"backward"; case "backward"->"left"; case "left"->"right"; default->"forward";
            };
            case "WAIT" -> {
                double v=1.0; try{v=Double.parseDouble(n.value);}catch(NumberFormatException ignored){}
                v=v>=10.0?0.5:v+0.5;
                n.value=String.format(java.util.Locale.ROOT,"%.1f",v);
            }
            case "LOOK" -> n.value=switch(n.value){
                case "north"->"east"; case "east"->"south"; case "south"->"west"; default->"north";
            };
            case "SAY" -> n.value=switch(n.value){
                case "Hello from RobOS!"->"Task complete!";
                case "Task complete!"->"I need a charge.";
                default->"Hello from RobOS!";
            };
            default -> { }
        }
    }
    String serialize(){
        StringBuilder out=new StringBuilder("ROBOS_FLOW|1\n");
        for(Node n:nodes){
            String encoded=Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(n.value.getBytes(StandardCharsets.UTF_8));
            out.append("NODE|").append(n.id).append('|').append(n.type).append('|')
                    .append(n.x).append('|').append(n.y).append('|').append(encoded).append('|')
                    .append(n.nextId==null?"":n.nextId).append('\n');
        }
        return out.toString();
    }
    String generatePython(){
        Node current=nodes.stream().filter(n->n.type.equals("START")).findFirst()
                .orElseThrow(()->new IllegalStateException("WORKFLOW NEEDS A START NODE"));
        StringBuilder py=new StringBuilder("# Generated by RobOS Flow\n");
        Set<String> seen=new HashSet<>(); int count=0;
        while(current!=null){
            if(!seen.add(current.id)) throw new IllegalStateException("CONNECTION LOOP DETECTED");
            if(++count>MAX_NODES) throw new IllegalStateException("WORKFLOW IS TOO LONG");
            switch(current.type){
                case "MOVE" -> py.append("move(\"").append(escape(current.value)).append("\")\n");
                case "WAIT" -> py.append("sleep(").append(validSeconds(current.value)).append(")\n");
                case "BREAK" -> py.append("break_block()\n");
                case "LOOK" -> py.append("look(\"").append(escape(current.value)).append("\")\n");
                case "USE" -> py.append("use()\n");
                case "SAY" -> py.append("say(\"").append(escape(current.value)).append("\")\n");
                default -> { }
            }
            current=find(current.nextId);
        }
        if(py.length()>32_000) throw new IllegalStateException("GENERATED PROGRAM IS TOO LARGE");
        return py.toString();
    }
    private void removeInvalidLinks(){
        for(Node n:nodes) if(n.nextId!=null && find(n.nextId)==null) n.nextId=null;
    }
    private static String validSeconds(String value){
        try{
            double s=Double.parseDouble(value);
            if(!Double.isFinite(s)) return "1.0";
            return Double.toString(Math.max(0.0,Math.min(30.0,s)));
        }catch(NumberFormatException ignored){return "1.0";}
    }
    private static String escape(String value){
        if(value==null) return "";
        String s=value.replace("\\","\\\\").replace("\"","\\\"").replace("\r"," ").replace("\n"," ");
        return s.substring(0,Math.min(500,s.length()));
    }
    private static String defaultValue(String type){
        return switch(type){
            case "MOVE"->"forward"; case "WAIT"->"1.0"; case "LOOK"->"north";
            case "SAY"->"Hello from RobOS!"; default->"";
        };
    }
    private static boolean allowed(String type){
        return "START".equals(type)||"MOVE".equals(type)||"WAIT".equals(type)||
                "BREAK".equals(type)||"LOOK".equals(type)||"USE".equals(type)||"SAY".equals(type);
    }
}
