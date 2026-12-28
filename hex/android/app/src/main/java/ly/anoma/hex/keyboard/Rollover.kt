package ly.anoma.hex.keyboard


internal class Rollover {
    private var held: Any? = null
    private var commit: (() -> Unit)? = null

    /** [key] went down: the key still held types now; [typeNow] types [key] early if another goes down. */
    fun down(key: Any, typeNow: (() -> Unit)? = null) {
        val earlier = commit; val other = held
        held = key; commit = typeNow
        if (other != null && other !== key) earlier?.invoke()
    }

    /** [key] lifted: true when it types now, false when a later key already made it type. */
    fun up(key: Any): Boolean {
        if (held !== key) return false
        held = null; commit = null
        return true
    }

    /** Commits and clears any held key before an out-of-plane action (such as a strip tap). */
    fun flush() {
        val earlier = commit; val other = held
        held = null; commit = null
        if (other != null) earlier?.invoke()
    }

    fun clear() { held = null; commit = null }
}
