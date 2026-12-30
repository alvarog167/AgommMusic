import com.agomm.music.*
fun main(a: Array<String>) = a.forEach { t -> println(t.padEnd(38) + Voice.orders(t, a[0] == "en").map { it.ask }) }
