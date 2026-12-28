import com.agomm.music.Account
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

/** Prueba de los avisos al entrar, con un servidor de mentira (AGOMM_TEST=1, AGOMM_RELEASE_URL=http://127.0.0.1:18431). */
fun main() {
    var answer = 401 to "bad"
    val s = HttpServer.create(InetSocketAddress("127.0.0.1", 18431), 0)
    s.createContext("/") { x ->
        x.requestBody.readAllBytes(); val b = "{\"error\":\"${answer.second}\"}".toByteArray()
        x.sendResponseHeaders(answer.first, b.size.toLong()); x.responseBody.write(b); x.close()
    }
    s.start()
    for (a in listOf(401 to "bad", 401 to "auth", 429 to "slow", 409 to "exists", 500 to "")) {
        answer = a
        println("$a → " + runCatching { Account.login("prueba@ejemplo.es", "noes-esta-1") }.exceptionOrNull()?.message)
    }
    s.stop(0)
}
