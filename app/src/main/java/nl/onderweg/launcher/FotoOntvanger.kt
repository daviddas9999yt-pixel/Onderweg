package nl.onderweg.launcher

import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Ontvangt foto's van je telefoon, alleen zolang het tankscherm open staat.
 * - Elke keer een nieuwe geheime code in het adres (die staat in de QR-code).
 * - De eerste telefoon die de pagina opent, is de enige die daarna nog mag sturen.
 * - Foto's blijven in het geheugen en worden nergens opgeslagen.
 * [opFoto] en [opSleutel] geven de tekst terug die op de telefoon verschijnt.
 */
class FotoOntvanger(
    private val ip: InetAddress,
    private val heeftSleutel: () -> Boolean,
    private val opSleutel: (String) -> String,
    private val opFoto: (ByteArray) -> String,
) {

    private val code = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val server = ServerSocket(0, 8, ip)
    @Volatile private var dicht = false
    private var telefoon: InetAddress? = null

    val adres: String get() = "http://${ip.hostAddress}:${server.localPort}/$code"

    fun start() {
        thread(isDaemon = true, name = "foto-ontvanger") {
            while (!dicht) {
                val s = try { server.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) { try { s.use(::behandel) } catch (_: Exception) { } }
            }
        }
    }

    fun stop() {
        dicht = true
        try { server.close() } catch (_: Exception) { }
    }

    @Synchronized
    private fun mag(wie: InetAddress): Boolean {
        if (telefoon == null) telefoon = wie
        return telefoon == wie
    }

    private fun behandel(s: Socket) {
        s.soTimeout = 20_000
        val inp = s.getInputStream().buffered()
        val eerste = regel(inp).split(' ')
        if (eerste.size < 2) return
        var lengte = -1
        var regels = 0
        while (true) {
            val h = regel(inp)
            if (h.isEmpty()) break
            if (++regels > 100) return
            if (h.startsWith("content-length:", ignoreCase = true)) lengte = h.substringAfter(':').trim().toIntOrNull() ?: -1
        }
        val pad = eerste[1].substringBefore('?')
        if (pad != "/$code" && !pad.startsWith("/$code/")) return stuur(s, 404, "Niet gevonden")
        if (dicht || !mag(s.inetAddress)) return stuur(s, 403, "Deze code is al in gebruik op een andere telefoon")

        when {
            eerste[0] == "GET" && pad == "/$code" -> stuur(s, 200, PAGINA.replace("@OPEN@", if (heeftSleutel()) "" else " open"), "text/html")
            eerste[0] == "POST" && (pad == "/$code/foto" || pad == "/$code/sleutel") -> {
                if (lengte !in 1..MAX_BYTES) return stuur(s, 413, "Deze foto is te groot")
                val foto = ByteArray(lengte)
                var n = 0
                while (n < lengte) {
                    val r = inp.read(foto, n, lengte - n)
                    if (r < 0) return
                    n += r
                }
                val antwoord = try { if (pad.endsWith("/foto")) opFoto(foto) else opSleutel(String(foto).trim()) } catch (_: Throwable) { null }
                if (antwoord != null) stuur(s, 200, antwoord) else stuur(s, 500, "Dat lukte niet. Vul het in op de radio.")
            }
            else -> stuur(s, 404, "Niet gevonden")
        }
    }

    private fun regel(i: InputStream): String {
        val b = StringBuilder()
        while (true) {
            val c = i.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) b.append(c.toChar())
            if (b.length > 8000) throw java.io.IOException("te lang")
        }
        return b.toString()
    }

    private fun stuur(s: Socket, status: Int, tekst: String, soort: String = "text/plain") {
        val body = tekst.toByteArray()
        val o = s.getOutputStream()
        o.write(("HTTP/1.1 $status X\r\nContent-Type: $soort; charset=utf-8\r\nContent-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").toByteArray())
        o.write(body)
        o.flush()
    }

    companion object {
        private const val MAX_BYTES = 15 * 1024 * 1024

        /** Het adres van de radio op de hotspot of wifi. Null = niet verbonden. */
        fun eigenAdres(): InetAddress? = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && !it.name.startsWith("rmnet") && !it.name.startsWith("tun") }
                .sortedByDescending { it.name.startsWith("wlan") }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        } catch (_: Exception) { null }

        // De telefoon maakt de foto eerst kleiner; dat gaat sneller en lost ook gedraaide foto's op.
        private val PAGINA = """<!doctype html><html lang="nl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Tankbeurt</title><style>
*{box-sizing:border-box}body{margin:0;background:#0a1220;color:#f3eee4;font:18px/1.4 system-ui,sans-serif;padding:28px 20px}
main{max-width:440px;margin:auto}h1{font-size:26px;font-weight:500;margin:0 0 20px}
section{background:#111c2e;border:1px solid #1d2b42;border-radius:16px;padding:18px;margin-bottom:16px}
h2{font-size:18px;font-weight:600;margin:0}p{margin:4px 0 14px;color:#a6b2c6;font-size:16px}
label{display:block;text-align:center;border-radius:12px;padding:15px;border:1px solid #e0a86e;color:#e0a86e;margin-top:10px}
label.v{background:#e0a86e;color:#0a1220;font-weight:600}label:focus-within{outline:3px solid #efe3cc;outline-offset:2px}
input[type=file]{position:absolute;opacity:0;width:1px;height:1px}
details{padding:0 4px}summary{color:#a6b2c6;padding:12px 0}form{display:flex;gap:10px}#sl{flex:1;min-width:0;font:inherit;padding:13px;border-radius:12px;border:1px solid #1d2b42;background:#111c2e;color:#f3eee4}
button{font:inherit;padding:13px 18px;border-radius:12px;border:1px solid #e0a86e;background:none;color:#e0a86e}output{display:block;margin-top:12px}output:empty{display:none}
</style></head><body><main><h1>Tankbeurt</h1>
<section><h2>Pomp en kilometerstand</h2><p>Kies ze gerust samen. De radio ziet zelf welke wat is.</p>
<label class="v">Kies uit je foto's<input type="file" accept="image/*" multiple></label>
<label>Maak foto<input type="file" accept="image/*" capture="environment"></label><div id="uit" aria-live="polite"></div></section>
<details@OPEN@><summary>Gemini-sleutel</summary><p>Eén keer plakken. Hij blijft op de radio.</p>
<form><input id="sl" type="password" autocomplete="off" autocapitalize="off" spellcheck="false" aria-label="Gemini-sleutel"><button>Bewaren</button></form>
<output aria-live="polite"></output></details>
</main><script>
async function klein(f){try{const u=URL.createObjectURL(f),i=new Image();i.src=u;await i.decode();
const s=Math.min(1,2200/Math.max(i.naturalWidth,i.naturalHeight)),c=document.createElement('canvas');
c.width=Math.round(i.naturalWidth*s);c.height=Math.round(i.naturalHeight*s);c.getContext('2d').drawImage(i,0,0,c.width,c.height);
URL.revokeObjectURL(u);return await new Promise(r=>c.toBlob(b=>r(b||f),'image/jpeg',.9))}catch(e){return f}}
async function stuur(p,b,o){try{const r=await fetch(location.pathname+p,{method:'POST',body:b});o.textContent=await r.text();return r.ok}
catch(e){o.textContent='Geen verbinding met de radio. Staat het tankscherm nog open?'}}
document.querySelectorAll('input[type=file]').forEach(n=>n.addEventListener('change',async()=>{const l=[...n.files].slice(0,4);n.value='';
const u=document.getElementById('uit');u.textContent='';for(const f of l){const o=document.createElement('output');o.textContent='Bezig met lezen…';u.append(o);await stuur('/foto',await klein(f),o)}}));
document.querySelector('form').addEventListener('submit',async e=>{e.preventDefault();const k=document.getElementById('sl'),v=k.value.trim();if(!v)return;
const o=document.querySelector('details output');o.textContent='Even controleren…';if(await stuur('/sleutel',v,o))k.value=''});
</script></body></html>"""
    }
}
