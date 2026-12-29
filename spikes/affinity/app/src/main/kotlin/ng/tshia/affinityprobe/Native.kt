package ng.tshia.affinityprobe

import com.sun.jna.Pointer

/** The Rust library (`native/src/ffi.rs`). Every call runs on the calling thread. */
object Native {
    private object Library {
        init {
            com.sun.jna.Native.register(Library::class.java, "affinity_probe")
        }

        external fun affinity_probe_cpus(): Pointer

        external fun affinity_probe_open(library: String): Pointer

        external fun affinity_probe_sample(ms: Int): Pointer

        external fun affinity_probe_close(): Pointer

        external fun affinity_probe_free(lines: Pointer)
    }

    fun cpus(): String = take(Library.affinity_probe_cpus())

    fun open(library: String): String = take(Library.affinity_probe_open(library))

    fun sample(ms: Int): String = take(Library.affinity_probe_sample(ms))

    fun close(): String = take(Library.affinity_probe_close())

    private fun take(lines: Pointer): String =
        try {
            lines.getString(0)
        } finally {
            Library.affinity_probe_free(lines)
        }
}
