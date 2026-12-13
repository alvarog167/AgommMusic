import com.agomm.music.*
import javax.swing.SwingUtilities

/**
 * Prueba de vincular el móvil con la cuenta, sin QR, contra el servidor local (como AccountCheck).
 * args: correo, contraseña [, contraseña nueva si la primera es temporal], segundos a esperar al móvil.
 */
fun main(args: Array<String>) {
    fun ok(c: Boolean, m: String) = println((if (c) "OK   " else "FAIL ") + m)
    YouTubeMusic.init(AppDirs.base)
    SwingUtilities.invokeAndWait { Player.init() }
    LinkServer.start()
    println("puerto ${LinkServer.port}, ips ${LinkServer.localIps()}, vinculado=${LinkServer.isLinked}")
    if (Account.email == null) {
        Account.login(args[0], args[1])
        if (Account.mustChange) Account.changePassword(args[2])
        AccountSync.afterLogin()
        Thread.sleep(500)
        while (AccountSync.syncing) Thread.sleep(200)
    }
    ok(Account.email != null && !Account.mustChange, "sesión abierta en el PC")
    AccountLink.refresh()
    println("tras avisar a la cuenta: vinculado=${LinkServer.isLinked} con ${LinkServer.deviceName}")
    val until = System.currentTimeMillis() + args.last().toLong() * 1000
    while (System.currentTimeMillis() < until && LinkServer.lastSync == 0L) Thread.sleep(500)
    ok(LinkServer.isLinked, "PC vinculado con ${LinkServer.deviceName}")
    ok(LinkServer.lastSync > 0, "el móvil ha hablado con el PC sin QR")
    LinkServer.stop()
    System.exit(0)
}
