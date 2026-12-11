#!/usr/bin/env sh
# {{jreleaserCreationStamp}}
# Komet's copy of JReleaser 1.22.0's jlink launcher (templates/jlink/jlink/bin/launcher.tpl), the
# template of launchKomet, profileKomet and debugKomet, with one step of its own on macOS, above
# the exec at the end.

##############################################################################
##
##  {{distributionExecutable}} start up script for UN*X
##
##############################################################################

# Attempt to set APP_HOME

# Resolve links: $0 may be a link
app_path=$0

# Need this for daisy-chained symlinks.
while
    APP_HOME=${app_path%"${app_path##*/}"}  # leaves a trailing /; empty if no leading path
    [ -h "$app_path" ]
do
    ls=$( ls -ld "$app_path" )
    link=${ls#*' -> '}
    case $link in
      /*)   app_path=$link ;;
      *)    app_path=$APP_HOME$link ;;
    esac
done

APP_HOME=$( cd "${APP_HOME:-./}.." && pwd -P ) || exit

APP_NAME="{{distributionExecutable}}"

# Use the maximum available, or set MAX_FD != -1 to use that value.
MAX_FD=maximum

warn () {
    echo "$*"
} >&2

die () {
    echo
    echo "$*"
    echo
    exit 1
} >&2

# OS specific support (must be 'true' or 'false').
cygwin=false
msys=false
darwin=false
nonstop=false
case "$( uname )" in
  CYGWIN* )         cygwin=true  ;;
  Darwin* )         darwin=true  ;;
  MSYS* | MINGW* )  msys=true    ;;
  NONSTOP* )        nonstop=true ;;
esac

JAVA_HOME=$APP_HOME
JAVACMD="$JAVA_HOME/bin/java"
JARSDIR="$APP_HOME/jars"
{{#distributionJavaMainModule}}
CLASSPATH="$JARSDIR"
{{/distributionJavaMainModule}}
{{^distributionJavaMainModule}}
CLASSPATH="$JARSDIR/*"
{{/distributionJavaMainModule}}

# Increase the maximum file descriptors if we can.
if ! "$cygwin" && ! "$darwin" && ! "$nonstop" ; then
    case $MAX_FD in #(
      max*)
        MAX_FD=$( ulimit -H -n ) ||
            warn "Could not query maximum file descriptor limit"
    esac
    case $MAX_FD in  #(
      '' | soft) :;; #(
      *)
        ulimit -n "$MAX_FD" ||
            warn "Could not set maximum file descriptor limit to $MAX_FD"
    esac
fi

# universal JVM options
{{#distributionJavaJvmOptionsUniversal}}
JAVA_OPTS="$JAVA_OPTS {{.}}"
{{/distributionJavaJvmOptionsUniversal}}
# unix JVM options
{{#distributionJavaJvmOptionsUnix}}
JAVA_OPTS="$JAVA_OPTS {{.}}"
{{/distributionJavaJvmOptionsUnix}}

# universal environment variables
{{#distributionJavaEnvironmentVariablesUniversal}}
export {{key}}="{{value}}"
{{/distributionJavaEnvironmentVariablesUniversal}}
# unix environment variables
{{#distributionJavaEnvironmentVariablesUnix}}
export {{key}}="{{value}}"
{{/distributionJavaEnvironmentVariablesUnix}}

# For Darwin, add options to specify how the application appears in the dock
if $darwin; then
    JAVA_OPTS="$JAVA_OPTS -Xdock:name=$APP_NAME"
    # osx JVM options
    {{#distributionJavaJvmOptionsOsx}}
    JAVA_OPTS="$JAVA_OPTS {{.}}"
    {{/distributionJavaJvmOptionsOsx}}
    # osx environment variables
    {{#distributionJavaEnvironmentVariablesOsx}}
    export {{key}}="{{value}}"
    {{/distributionJavaEnvironmentVariablesOsx}}
else
    NOOP=""
    # linux JVM options
    {{#distributionJavaJvmOptionsLinux}}
    JAVA_OPTS="$JAVA_OPTS {{.}}"
    {{/distributionJavaJvmOptionsLinux}}
    # linux environment variables
    {{#distributionJavaEnvironmentVariablesLinux}}
    export {{key}}="{{value}}"
    {{/distributionJavaEnvironmentVariablesLinux}}
fi

# Collect all arguments for the java command, stacking in reverse order:
#   * args from the command line
#   * the main class name
#   * -classpath
#   * -Dkey settings
#   * DEFAULT_JAVA_OPTS and $JAVA_OPTS environment variables.

# For Cygwin or MSYS, switch paths to Windows format before running java
if "$cygwin" || "$msys" ; then
    APP_HOME=$( cygpath --path --mixed "$APP_HOME" )
    CLASSPATH=$( cygpath --path --mixed "$CLASSPATH" )

    JAVACMD=$( cygpath --unix "$JAVACMD" )

    # Now convert the arguments - kludge to limit ourselves to /bin/sh
    for arg do
        if
            case $arg in
              -*)   false ;;
              /?*)  t=${arg#/} t=/${t%%/*}
                    [ -e "$t" ] ;;
              *)    false ;;
            esac
        then
            arg=$( cygpath --path --ignore --mixed "$arg" )
        fi

        shift                   # remove old arg
        set -- "$@" "$arg"      # push replacement arg
    done
fi

# Collect all arguments for the java command;
#   * $DEFAULT_JAVA_OPTS and $JAVA_OPTS can contain fragments of
#     shell script including quotes and variable substitutions, so put them in
#     double quotes to make sure that they get re-expanded; and
#   * put everything else in single quotes, so that it's not re-expanded.

{{#distributionJavaMainModule}}
set -- \
        -p "$CLASSPATH" \
        -m {{distributionJavaMainModule}}/{{distributionJavaMainClass}} \
        "$@"
{{/distributionJavaMainModule}}
{{^distributionJavaMainModule}}
{{#distributionJavaMainClass}}
set -- \
        -classpath "$CLASSPATH" \
        {{distributionJavaMainClass}} \
        "$@"
{{/distributionJavaMainClass}}
{{^distributionJavaMainClass}}
set -- \
        -classpath "$CLASSPATH" \
        -jar "${JARSDIR}/{{distributionJavaMainJar}}" \
        "$@"
{{/distributionJavaMainClass}}
{{/distributionJavaMainModule}}

if ! command -v xargs >/dev/null 2>&1
then
    die "xargs is not available"
fi

eval "set -- $(
        printf '%s\n' "$DEFAULT_JAVA_OPTS $JAVA_OPTS" |
        xargs -n1 |
        sed ' s~[^-[:alnum:]+,./:=@_]~\\&~g; ' |
        tr '\n' ' '
    )" '"$@"'

# On macOS the name in the menu bar and the icon in the Dock are those of the app bundle the
# running program is in. bin/java is in none, so macOS would call Komet "java" and give it a
# terminal's icon. Run java as Komet.app/Contents/MacOS/java instead: a link to bin/java in a small
# bundle made here, one per image. It lives outside the image, so a signed installer holds no
# unsigned bundle and a read-only image still works. If it cannot be made, bin/java runs as before
# (IKE-Network/ike-issues#1457).
if $darwin; then
    BUNDLE_KEY=$( printf '%s' "$APP_HOME" | cksum | cut -d ' ' -f 1 )
    BUNDLE="$HOME/Library/Caches/dev.ikm.komet/launchers/$BUNDLE_KEY/Komet.app"
    if mkdir -p "$BUNDLE/Contents/MacOS" "$BUNDLE/Contents/Resources" 2>/dev/null &&
        printf '%s\n' \
            '<?xml version="1.0" encoding="UTF-8"?>' \
            '<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">' \
            '<plist version="1.0">' \
            '<dict>' \
            '    <key>CFBundleName</key><string>Komet</string>' \
            '    <key>CFBundleDisplayName</key><string>Komet</string>' \
            '    <key>CFBundleIdentifier</key><string>dev.ikm.komet.desktop.image</string>' \
            '    <key>CFBundlePackageType</key><string>APPL</string>' \
            '    <key>CFBundleExecutable</key><string>java</string>' \
            '    <key>CFBundleIconFile</key><string>Komet</string>' \
            '    <key>NSHighResolutionCapable</key><true/>' \
            '</dict>' \
            '</plist>' > "$BUNDLE/Contents/Info.plist" 2>/dev/null &&
        { [ ! -f "$APP_HOME/conf/KOMET.icns" ] ||
            cp -f "$APP_HOME/conf/KOMET.icns" "$BUNDLE/Contents/Resources/Komet.icns"; } 2>/dev/null &&
        ln -sfn "$JAVACMD" "$BUNDLE/Contents/MacOS/java" 2>/dev/null
    then
        JAVACMD="$BUNDLE/Contents/MacOS/java"
    fi
fi

exec "$JAVACMD" "$@"