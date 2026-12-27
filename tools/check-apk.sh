#!/usr/bin/env bash
# 检查 APK 内容。
# 用法：tools/check-apk.sh [--require-daemon] <apk>
# 检查项：
#   1. META-INF/xposed/{java_init.list,module.prop,scope.list} 存在，java_init.list 指向
#      com.zeaolv.astop.probe.ProbeEntry，且该类名及生命周期回调在 classes*.dex 里完整存在；
#      scope.list 含系统框架 system（现代模块的 android 是普通包，探针进不了 system_server）；
#      所有 libxposed Hooker 实现类的 intercept(Chain) 未被 R8 裁剪，且不使用 PASSTHROUGH 异常模式
#   2. 合并后清单里 XposedProvider 与 FileProvider 都在，且 authority 以 applicationId 开头
#   3. assets/core/arm64-v8a/astopd 与 astopd.sig 在 base.apk 里：
#      带 --require-daemon（release 用）时缺失即失败，否则只警告（debug CI 无 native 产物）
# 依赖：unzip、grep、awk、python3，以及 $ANDROID_HOME/build-tools 最高版本的 aapt2。
# 失败项全部列出后以非零状态退出。
set -euo pipefail

usage() {
    sed -n '2,3p' "$0" | sed 's/^# \{0,1\}//' >&2
    exit 2
}

require_daemon=0
apk=""
while [[ $# -gt 0 ]]; do
    case "$1" in
        --require-daemon)
            require_daemon=1
            shift
            ;;
        -h | --help)
            usage
            ;;
        -*)
            echo "错误：未知选项 $1" >&2
            usage
            ;;
        *)
            [[ -z "$apk" ]] || usage
            apk="$1"
            shift
            ;;
    esac
done

[[ -n "$apk" ]] || usage
if [[ ! -f "$apk" ]]; then
    echo "错误：找不到 $apk" >&2
    exit 1
fi

failures=0
fail() {
    echo "失败：$*" >&2
    failures=$((failures + 1))
}
ok() {
    echo "通过：$*"
}
warn() {
    echo "警告：$*" >&2
}

entries="$(unzip -Z1 "$apk")"
has_entry() {
    grep -Fxq -- "$1" <<<"$entries"
}

# 1. META-INF/xposed 与入口类
probe_class="com.zeaolv.astop.probe.ProbeEntry"
for f in java_init.list module.prop scope.list; do
    has_entry "META-INF/xposed/$f" || fail "缺少 META-INF/xposed/$f"
done
if has_entry "META-INF/xposed/java_init.list"; then
    listed="$(unzip -p "$apk" META-INF/xposed/java_init.list | sed 's/\r$//' | grep -Ev '^[[:space:]]*(#|$)' || true)"
    if [[ "$listed" == "$probe_class" ]]; then
        ok "java_init.list 指向 $probe_class"
    else
        fail "java_init.list 内容应只有 $probe_class，实际：${listed:-<空>}"
    fi
fi
if has_entry "META-INF/xposed/scope.list"; then
    scopes="$(unzip -p "$apk" META-INF/xposed/scope.list | sed 's/\r$//')"
    if grep -qx 'system' <<<"$scopes"; then
        ok "scope.list 含系统框架 system"
    else
        fail "scope.list 缺少 system（系统框架），实际：${scopes:-<空>}"
    fi
fi

# 用 grep -c 读完整个输入：grep -q 提前退出会让 unzip 收到 SIGPIPE，在 pipefail 下误报
dex_descriptor="L${probe_class//./\/};"
hits="$(unzip -p "$apk" 'classes*.dex' | grep -aFc -- "$dex_descriptor" || true)"
if [[ "${hits:-0}" -gt 0 ]]; then
    ok "入口类 $dex_descriptor 在 dex 中未被混淆"
else
    fail "classes*.dex 里找不到 $dex_descriptor：入口类被混淆或被裁剪"
fi

# 检查 DEX 里的 libxposed 契约：
# 1) ProbeEntry 的生命周期回调（onModuleLoaded / onPackageReady / onSystemServerStarting）未被裁剪
# 2) 每个实现 XposedInterface$Hooker 的具体类都有可执行的 intercept(Chain): Object
#    （R8 裁剪或脱糖丢失它会让 system_server 抛 AbstractMethodError 而卡开机）
# 3) 异常模式用 PROTECTIVE，不得引用 PASSTHROUGH
py=""
for cand in python3 python; do
    if command -v "$cand" >/dev/null 2>&1 \
        && "$cand" -c 'import sys; raise SystemExit(0 if sys.version_info >= (3, 7) else 1)' >/dev/null 2>&1; then
        py="$cand"
        break
    fi
done

if [[ -z "$py" ]]; then
    fail "找不到 python3，无法校验 classes*.dex 中的 libxposed Hooker 完整性"
else
    if dex_check_out="$("$py" - "$apk" "$dex_descriptor" <<'PY' 2>&1
import struct
import sys
import zipfile

apk_path, probe_desc = sys.argv[1], sys.argv[2]
HOOKER_DESC = "Lio/github/libxposed/api/XposedInterface$Hooker;"
CHAIN_DESC = "Lio/github/libxposed/api/XposedInterface$Chain;"
EXC_MODE_DESC = "Lio/github/libxposed/api/XposedInterface$ExceptionMode;"
REQUIRED_ENTRY_METHODS = {"onModuleLoaded", "onPackageReady", "onSystemServerStarting"}

def read_uleb128(buf, off):
    val = 0
    shift = 0
    while True:
        b = buf[off]
        off += 1
        val |= (b & 0x7F) << shift
        if (b & 0x80) == 0:
            return val, off
        shift += 7

def inspect_dex(data):
    if len(data) < 112 or not data.startswith(b"dex\n"):
        return [], [], set(), False, False
    string_ids_size, string_ids_off = struct.unpack_from("<II", data, 56)
    type_ids_size, type_ids_off = struct.unpack_from("<II", data, 64)
    proto_ids_size, proto_ids_off = struct.unpack_from("<II", data, 72)
    field_ids_size, field_ids_off = struct.unpack_from("<II", data, 80)
    method_ids_size, method_ids_off = struct.unpack_from("<II", data, 88)
    class_defs_size, class_defs_off = struct.unpack_from("<II", data, 96)

    strings = []
    for i in range(string_ids_size):
        (s_off,) = struct.unpack_from("<I", data, string_ids_off + i * 4)
        _, p = read_uleb128(data, s_off)
        end = data.index(0, p)
        strings.append(data[p:end].decode("utf-8", "replace"))

    types = [
        strings[struct.unpack_from("<I", data, type_ids_off + i * 4)[0]]
        for i in range(type_ids_size)
    ]

    protos = []
    for i in range(proto_ids_size):
        _, ret_idx, params_off = struct.unpack_from("<III", data, proto_ids_off + i * 12)
        params = []
        if params_off != 0:
            (psz,) = struct.unpack_from("<I", data, params_off)
            for j in range(psz):
                (tidx,) = struct.unpack_from("<H", data, params_off + 4 + j * 2)
                params.append(types[tidx])
        protos.append((tuple(params), types[ret_idx]))

    has_protective = False
    has_passthrough = False
    for i in range(field_ids_size):
        cls_idx, _, name_idx = struct.unpack_from("<HHI", data, field_ids_off + i * 8)
        if types[cls_idx] == EXC_MODE_DESC:
            name = strings[name_idx]
            if name == "PROTECTIVE":
                has_protective = True
            elif name == "PASSTHROUGH":
                has_passthrough = True

    methods = [
        struct.unpack_from("<HHI", data, method_ids_off + i * 8)
        for i in range(method_ids_size)
    ]

    hooker_classes = []
    broken_hookers = []
    probe_entry_methods = set()

    for i in range(class_defs_size):
        cls_idx, acc, _, iface_off, _, _, cdata_off, _ = struct.unpack_from(
            "<IIIIIIII", data, class_defs_off + i * 32
        )
        cls_name = types[cls_idx]
        ifaces = []
        if iface_off != 0:
            (isz,) = struct.unpack_from("<I", data, iface_off)
            for j in range(isz):
                (tidx,) = struct.unpack_from("<H", data, iface_off + 4 + j * 2)
                ifaces.append(types[tidx])

        is_concrete_hooker = HOOKER_DESC in ifaces and (acc & 0x0600) == 0
        is_probe_entry = cls_name == probe_desc
        if not is_concrete_hooker and not is_probe_entry:
            continue

        vmethods = []
        if cdata_off != 0:
            off = cdata_off
            sf, off = read_uleb128(data, off)
            inf, off = read_uleb128(data, off)
            dm, off = read_uleb128(data, off)
            vm, off = read_uleb128(data, off)
            for _ in range(sf + inf):
                _, off = read_uleb128(data, off)
                _, off = read_uleb128(data, off)
            for _ in range(dm):
                _, off = read_uleb128(data, off)
                _, off = read_uleb128(data, off)
                _, off = read_uleb128(data, off)
            mid = 0
            for _ in range(vm):
                diff, off = read_uleb128(data, off)
                _, off = read_uleb128(data, off)
                code_off, off = read_uleb128(data, off)
                mid += diff
                _, proto_idx, name_idx = methods[mid]
                vmethods.append((strings[name_idx], protos[proto_idx], code_off))

        if is_probe_entry:
            for name, _, code_off in vmethods:
                if code_off != 0:
                    probe_entry_methods.add(name)

        if is_concrete_hooker:
            hooker_classes.append(cls_name)
            has_intercept = any(
                name == "intercept"
                and proto == ((CHAIN_DESC,), "Ljava/lang/Object;")
                and code_off != 0
                for name, proto, code_off in vmethods
            )
            if not has_intercept:
                broken_hookers.append(cls_name)

    return hooker_classes, broken_hookers, probe_entry_methods, has_protective, has_passthrough

all_hookers = []
all_broken = []
entry_methods = set()
saw_protective = False
saw_passthrough = False

with zipfile.ZipFile(apk_path, "r") as zf:
    for name in zf.namelist():
        if name.startswith("classes") and name.endswith(".dex"):
            hc, bh, pm, prot, passthru = inspect_dex(zf.read(name))
            all_hookers.extend(hc)
            all_broken.extend(bh)
            entry_methods.update(pm)
            saw_protective = saw_protective or prot
            saw_passthrough = saw_passthrough or passthru

errors = []
missing_entry = sorted(REQUIRED_ENTRY_METHODS - entry_methods)
if missing_entry:
    errors.append(f"ProbeEntry 缺少生命周期回调：{', '.join(missing_entry)}")
if not all_hookers:
    errors.append("classes*.dex 中未找到实现 XposedInterface$Hooker 的具体类")
if all_broken:
    errors.append(
        "以下 Hooker 实现类缺少可执行方法 intercept(XposedInterface$Chain): Object（疑似被 R8 裁剪）："
        + ", ".join(all_broken)
    )
if saw_passthrough:
    errors.append("classes*.dex 引用了 ExceptionMode.PASSTHROUGH（应使用 PROTECTIVE 防止击穿 system_server）")
if not saw_protective:
    errors.append("classes*.dex 未引用 ExceptionMode.PROTECTIVE")

if errors:
    for err in errors:
        print(err)
    sys.exit(1)
print(f"hookers={','.join(all_hookers)} mode=PROTECTIVE")
PY
    )"; then
        dex_check_out="$(tr -d '\r' <<<"$dex_check_out")"
        ok "libxposed DEX 契约完整（$dex_check_out）"
    else
        while IFS= read -r line; do
            line="${line%$'\r'}"
            if [[ -n "$line" ]]; then
                fail "$line"
            fi
        done <<<"$dex_check_out"
        if [[ -z "$dex_check_out" ]]; then
            fail "libxposed DEX 契约校验异常退出"
        fi
    fi
fi

# 2. 清单中的 provider authority
aapt2=""
if [[ -n "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" ]]; then
    sdk="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
    latest="$(ls -1 "$sdk/build-tools" 2>/dev/null | sort -V | tail -n1 || true)"
    [[ -n "$latest" && -x "$sdk/build-tools/$latest/aapt2" ]] && aapt2="$sdk/build-tools/$latest/aapt2"
fi
if [[ -z "$aapt2" ]] && command -v aapt2 >/dev/null 2>&1; then
    aapt2="$(command -v aapt2)"
fi

if [[ -z "$aapt2" ]]; then
    fail "找不到 aapt2（需要 \$ANDROID_HOME/build-tools/<最高版本>/aapt2），无法检查清单"
else
    app_id="$("$aapt2" dump packagename "$apk" | tr -d '\r' | head -n1)"
    if [[ -z "$app_id" ]]; then
        fail "读不出 applicationId"
    else
        # 输出每个 provider 一行：<name>|<authorities>
        providers="$("$aapt2" dump xmltree --file AndroidManifest.xml "$apk" | tr -d '\r' | awk '
            function flush() {
                if (inprov) print name "|" auth
                inprov = 0; name = ""; auth = ""
            }
            /^[[:space:]]*E: / { flush(); inprov = ($0 ~ /E: provider /); next }
            # aapt2 的属性名可能带完整命名空间，按资源 id 匹配最稳：name = 0x01010003，authorities = 0x01010018
            inprov && /A: .*name\(0x01010003\)=/ {
                v = $0; sub(/^[^=]*="/, "", v); sub(/".*$/, "", v); name = v
            }
            inprov && /A: .*authorities\(0x01010018\)=/ {
                v = $0; sub(/^[^=]*="/, "", v); sub(/".*$/, "", v); auth = v
            }
            END { flush() }
        ')"
        for want in "io.github.libxposed.service.XposedProvider" "androidx.core.content.FileProvider"; do
            line="$(grep -F -- "$want|" <<<"$providers" | head -n1 || true)"
            if [[ -z "$line" ]]; then
                fail "合并后的清单里没有 $want"
                continue
            fi
            auth_list="${line#*|}"
            if [[ -z "$auth_list" ]]; then
                fail "$want 没有 authorities"
                continue
            fi
            bad=0
            IFS=';' read -ra auths <<<"$auth_list"
            for a in "${auths[@]}"; do
                if [[ "$a" != "$app_id."* ]]; then
                    fail "$want 的 authority 必须以 applicationId（$app_id）开头，实际：$a"
                    bad=1
                fi
            done
            [[ "$bad" == 0 ]] && ok "$want 的 authority $auth_list"
        done
    fi
fi

# 3. 守护进程与签名
for f in astopd astopd.sig; do
    path="assets/core/arm64-v8a/$f"
    if has_entry "$path"; then
        ok "APK 内含 $path"
    elif [[ "$require_daemon" == 1 ]]; then
        fail "缺少 $path（--require-daemon）。守护进程热更新从 base.apk 读取，不得缺失或拆进 split APK"
    else
        warn "缺少 $path（未带 --require-daemon，只警告）"
    fi
done

if [[ "$failures" -gt 0 ]]; then
    echo "APK 检查未通过：$failures 项失败（$apk）" >&2
    exit 1
fi
echo "APK 检查通过：$apk"
