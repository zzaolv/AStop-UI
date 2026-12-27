#!/bin/sh
# 按当前提交计算 CalVer 版本，输出一行「版本名 版本号」，如 26.12.24+a1b2c3d.7 26122401。
#   版本名：YY.MM.DD+提交短哈希.变更数。日期取提交时间的 UTC 日期，月和日不补零；变更数是上次发布之后到本提交的提交数。
#   版本号：YY×1000000 + MM×10000 + DD×100 + 当天第几次发布（从 1 起）。
# 用法：sh tools/version.sh [标签前缀] [路径...]，给出路径时只数改动过这些路径的提交。
# 发布标签是「前缀 + 版本名」。浅克隆没有历史与标签，变更数不准，发布时要检出完整历史。
set -eu
prefix="${1:-v}"
[ $# -eq 0 ] || shift

read -r yy mm dd <<EOF
$(TZ=UTC0 git log -1 --format=%cd --date=format-local:'%y %m %d')
EOF
mm="${mm#0}"
dd="${dd#0}"
date="$yy.$mm.$dd"
commit="$(git rev-parse HEAD | cut -c1-7)"
# 从父提交找起：本提交自己的发布标签不算上次发布
last="$(git describe --tags --abbrev=0 --match "${prefix}[0-9]*" HEAD^ 2>/dev/null || true)"
changes="$(git rev-list --count "${last:+$last..}HEAD" -- "$@")"
released="$(git tag --merged HEAD^ --list "$prefix$date+*" 2>/dev/null | wc -l)"
echo "$date+$commit.$changes $((yy * 1000000 + mm * 10000 + dd * 100 + released + 1))"
