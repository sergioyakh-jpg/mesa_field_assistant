package it.mesa.fieldassistant
object FiberRules {
    const val PROFILE = "FiberCop · CREATION 23/11/2026"
    private val names = arrayOf("Rosso","Verde","Giallo","Marrone","Blu","Viola","Nero","Rosa","Arancione","Turchese","Bianco","Grigio")
    private val colors = intArrayOf(0xffe53935.toInt(),0xff29954b.toInt(),0xfff4d03f.toInt(),0xff795039.toInt(),0xff2264d8.toInt(),0xff9149ca.toInt(),0xff171717.toInt(),0xffee92b7.toInt(),0xfff28c28.toInt(),0xff28c6ca.toInt(),0xffffffff.toInt(),0xff92969c.toInt())
    class Cable(name: String,@JvmField val total:Int,@JvmField val tubes:Int,@JvmField val per:Int) {
        @JvmField val name = name.trim()
        init {require(this.name.isNotEmpty()){"Nome cavo obbligatorio"};require(per in listOf(12,24,36)){"Fibre per tubetto: 12, 24 o 36"};require(tubes in 1..96 && total==tubes*per){"Totale FO deve essere uguale a tubetti × fibre/tubetto (1–96 tubetti)"}}
    }
    class Fiber(@JvmField val number:Int,@JvmField val tube:Int,@JvmField val position:Int,@JvmField val marks:Int,@JvmField val color:Int,@JvmField val name:String,@JvmField val tubeName:String,@JvmField val transparent:Boolean) {
        fun description()="FO $number · T$tube ($tubeName) · pos. $position · $name"
    }
    class Pair(@JvmField val source:Int,@JvmField val target:Int)
    @JvmStatic fun defaultPer(total:Int)=if(total in listOf(72,96,144,192))24 else 12
    @JvmStatic fun at(c:Cable,number:Int):Fiber {
        require(number in 1..c.total){"FO $number fuori range 1–${c.total} (${c.name})"}
        val t=(number-1)/c.per+1;val p=(number-1)%c.per+1;val i=(p-1)%12;val m=(p-1)/12
        val tr=i==6&&m>0
        val name=(if(tr)"Trasparente" else names[i])+when(m){1->" · tacca singola";2->" · doppia tacca";else->""}
        return Fiber(number,t,p,m,if(tr)0xfff3f5f7.toInt() else colors[i],name,names.getOrNull(t-1)?:"Colore da verificare",tr)
    }
    @JvmStatic fun number(c:Cable,tube:Int,position:Int):Int {require(tube in 1..c.tubes && position in 1..c.per){"Tubetto o posizione fuori range"};return (tube-1)*c.per+position}
    @JvmStatic fun range(source:Cable,target:Cable,startSource:Int,startTarget:Int,count:Int,usedSource:Set<Int>,usedTarget:Set<Int>):List<Pair> {
        require(count in 1..minOf(source.total,target.total)){"Quantità giunzioni non valida"}
        require(startSource in 1..source.total-count+1&&startTarget in 1..target.total-count+1){"Intervallo oltre la fine del cavo"}
        return List(count){i->val a=startSource+i;val b=startTarget+i;require(a !in usedSource){"FO alimentazione $a già utilizzata"};require(b !in usedTarget){"FO destinazione $b già utilizzata"};Pair(a,b)}
    }
    @JvmStatic fun tray(order:Int):String {require(order>=1){"Numero giunzione non valido"};val p=(order-1)%8;return "Cartella ${(order-1)/8+1} · quartina ${p/4+1} · pos. ${p+1} ${names[p]}"}
}
