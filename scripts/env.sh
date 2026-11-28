# Sourced by scripts/check.sh: the toolchain from CLAUDE.md (*Toolchain*). Sets only what is unset,
# so CI's own setup wins.
: "${JAVA_HOME:=/usr/lib/jvm/java-21-openjdk}"
: "${ANDROID_HOME:=$HOME/Android/Sdk}"
: "${ANDROID_NDK_HOME:=$ANDROID_HOME/ndk/30.0.16248370}"
export JAVA_HOME ANDROID_HOME ANDROID_NDK_HOME
case ":$PATH:" in *":$HOME/.cargo/bin:"*) ;; *) PATH="$HOME/.cargo/bin:$PATH" ;; esac
export PATH
