package it.mesa.fieldassistant;
import java.util.*;

public final class FiberRules {
    private FiberRules() {}
    public static final String PROFILE = "FiberCop · CREATION 23/11/2026";
    private static final String[] NAMES = {"Rosso","Verde","Giallo","Marrone","Blu","Viola","Nero","Rosa","Arancione","Turchese","Bianco","Grigio"};
    private static final int[] COLORS = {0xffe53935,0xff29954b,0xfff4d03f,0xff795039,0xff2264d8,0xff9149ca,0xff171717,0xffee92b7,0xfff28c28,0xff28c6ca,0xffffffff,0xff92969c};
    public static final class Cable {
        public final String name; public final int total,tubes,per;
        public Cable(String name,int total,int tubes,int per) {
            if(name==null || name.trim().isEmpty()) throw new IllegalArgumentException("Nome cavo obbligatorio");
            if(per!=12 && per!=24 && per!=36) throw new IllegalArgumentException("Fibre per tubetto: 12, 24 o 36");
            if(tubes<1 || tubes>96 || total != tubes*per) throw new IllegalArgumentException("Totale FO deve essere uguale a tubetti × fibre/tubetto (1–96 tubetti)");
            this.name=name.trim(); this.total=total; this.tubes=tubes; this.per=per;
        }
    }
    public static int defaultPer(int total) {
        switch(total){case 12: case 24: case 48: return 12; case 72: case 96: case 144: case 192: return 24; default: return 12;}
    }
    public static final class Fiber {
        public final int number,tube,position,marks,color; public final String name,tubeName;
        public final boolean transparent;
        private Fiber(int n,int t,int p,int m,int c,String name,String tn,boolean tr) {
            number=n;tube=t;position=p;marks=m;color=c;this.name=name;tubeName=tn;transparent=tr;
        }
        public String description() { return "FO "+number+" · T"+tube+" ("+tubeName+") · pos. "+position+" · "+name; }
    }
    public static Fiber at(Cable c,int number) {
        if(number<1 || number>c.total) throw new IllegalArgumentException("FO "+number+" fuori range 1–"+c.total+" ("+c.name+")");
        int t=(number-1)/c.per+1,p=(number-1)%c.per+1,i=(p-1)%12,m=(p-1)/12;
        boolean transparent=i==6 && m>0;
        String name=(transparent?"Trasparente":NAMES[i])+(m==1?" · tacca singola":m==2?" · doppia tacca":"");
        String tn=t<=12?NAMES[t-1]:"Colore da verificare";
        return new Fiber(number,t,p,m,transparent?0xfff3f5f7:COLORS[i],name,tn,transparent);
    }
    public static int number(Cable c,int tube,int position) {
        if(tube<1||tube>c.tubes||position<1||position>c.per) throw new IllegalArgumentException("Tubetto o posizione fuori range");
        return (tube-1)*c.per+position;
    }
    public static final class Pair {
        public final int source,target;
        public Pair(int s,int t){source=s;target=t;}
    }
    public static List<Pair> range(Cable source,Cable target,int startSource,int startTarget,int count,Set<Integer> usedSource,Set<Integer> usedTarget) {
        if(count<1||count>Math.min(source.total,target.total)) throw new IllegalArgumentException("Quantità giunzioni non valida");
        if(startSource<1||startTarget<1||startSource>source.total-count+1||startTarget>target.total-count+1) throw new IllegalArgumentException("Intervallo oltre la fine del cavo");
        List<Pair> out=new ArrayList<>();
        for(int i=0;i<count;i++){
            int a=startSource+i,b=startTarget+i;
            if(usedSource.contains(a)) throw new IllegalArgumentException("FO alimentazione "+a+" già utilizzata");
            if(usedTarget.contains(b)) throw new IllegalArgumentException("FO destinazione "+b+" già utilizzata");
            out.add(new Pair(a,b));
        }
        return out;
    }
    public static String tray(int order) {
        if(order<1) throw new IllegalArgumentException("Numero giunzione non valido");
        int p=(order-1)%8;
        return "Cartella "+((order-1)/8+1)+" · quartina "+(p/4+1)+" · pos. "+(p+1)+" "+NAMES[p];
    }
}
