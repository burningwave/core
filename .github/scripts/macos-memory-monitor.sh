#!/bin/bash
#
# Runs a command on a macOS runner while a background monitor samples the memory of the runner and of the JVM that
# Surefire forks for the tests. The samples go to the log of the step and to the files in MEMORY_MONITOR_DIR (by default
# $RUNNER_TEMP/memory-monitor), which the workflow uploads as an artifact.
#
# Some macOS jobs stopped responding until the timeout and left no log. If the memory pressure of the runner stays
# critical, or the free disk space runs out, the monitor logs the state of the runner and of the test JVM, saves a thread
# dump of the JVM and kills it, so that the job fails with its log instead of losing the runner.
#
# Usage: macos-memory-monitor.sh <command> [<argument>...]

set -u

monitor_dir=${MEMORY_MONITOR_DIR:-${RUNNER_TEMP:-/tmp}/memory-monitor}
sampling_interval=2
log_interval=30
native_memory_interval=60
critical_samples_before_kill=5
minimum_free_disk_mb=1024

java=${JAVA_HOME:+$JAVA_HOME/bin/}java
jcmd=${JAVA_HOME:+$JAVA_HOME/bin/}jcmd

mkdir -p "$monitor_dir"
samples_file=$monitor_dir/samples.csv
log_file=$monitor_dir/monitor.log
native_memory_file=$monitor_dir/native-memory.txt

log() {
	printf '[memory monitor %s] %s\n' "$(date -u +%H:%M:%S)" "$*" | tee -a "$log_file"
}

run_with_timeout() {
	local seconds=$1
	shift
	"$@" &
	local command_pid=$!
	( sleep "$seconds"; kill -9 "$command_pid" ) > /dev/null 2>&1 &
	local killer_pid=$!
	wait "$command_pid"
	local status=$?
	kill "$killer_pid" > /dev/null 2>&1
	return $status
}

test_jvm_pid() {
	pgrep -f 'bin/java .*surefirebooter' | head -n 1
}

maven_pid() {
	pgrep -f 'classworlds\.launcher\.Launcher' | head -n 1
}

rss_mb() {
	[ -n "$1" ] && ps -o rss= -p "$1" 2> /dev/null | awk '{printf "%d", $1 / 1024}'
}

thread_count() {
	[ -n "$1" ] && ps -M -p "$1" 2> /dev/null | awk 'END {if (NR > 1) printf "%d", NR - 1}'
}

system_sample() {
	local pressure available swap load disk
	pressure=$(sysctl -n kern.memorystatus_vm_pressure_level 2> /dev/null)
	available=$(sysctl -n kern.memorystatus_level 2> /dev/null)
	swap=$(sysctl -n vm.swapusage 2> /dev/null | awk '{
		for (i = 1; i < NF; i++) {
			if ($i == "total") total = $(i + 2)
			if ($i == "used") used = $(i + 2)
		}
	} END {printf "%d,%d", used, total}')
	load=$(sysctl -n vm.loadavg 2> /dev/null | awk '{print $2}')
	disk=$(df -m "${GITHUB_WORKSPACE:-$HOME}" 2> /dev/null | awk 'NR == 2 {print $4}')
	vm_stat | awk -v head="${pressure},${available}" -v tail="${swap:-0,0},${load},${disk}" '
		NR == 1 {
			page_size = $0
			sub(/.*page size of /, "", page_size)
			sub(/ bytes.*/, "", page_size)
			next
		}
		{
			name = $0
			sub(/:.*/, "", name)
			gsub(/"/, "", name)
			value = $NF
			sub(/\.$/, "", value)
			pages[name] = value
		}
		END {
			mb = page_size / 1048576
			printf "%s,%d,%d,%d,%d,%d,%d,%d,%d,%s\n", head, pages["Pages free"] * mb, pages["Pages active"] * mb,
				pages["Pages inactive"] * mb, pages["Pages speculative"] * mb, pages["Pages wired down"] * mb,
				pages["Pages occupied by compressor"] * mb, pages["Pages stored in compressor"] * mb,
				pages["Swapouts"], tail
		}'
}

pressure_name() {
	case $1 in
		1) echo normal ;;
		2) echo warning ;;
		4) echo critical ;;
		*) echo "unknown ($1)" ;;
	esac
}

describe_sample() {
	echo "$1" | awk -F, -v pressure="$(pressure_name "$(echo "$1" | cut -d, -f3)")" '{
		printf "pressure %s, available %s%%, free %dM, active %dM, inactive %dM, wired %dM, compressor %dM, swap %dM of %dM, load %s, free disk %sM", pressure, $4, $5, $6, $7, $9, $10, $13, $14, $15, $16
		if ($17 != "") printf "; test JVM %s: RSS %dM, %d threads", $17, $18, $19
		if ($20 != "") printf "; Maven RSS %dM", $20
	}'
}

native_memory_summary() {
	local output
	output=$(run_with_timeout 30 "$jcmd" "$1" VM.native_memory summary scale=MB 2>&1)
	{
		echo "=== $(date -u +%H:%M:%S) test JVM $1"
		echo "$output"
	} >> "$native_memory_file"
	log "native memory of the test JVM: $(echo "$output" | awk '
		/^Total:/ {
			match($0, /committed=[0-9]+/)
			total = substr($0, RSTART + 10, RLENGTH - 10)
		}
		/^-/ {
			name = $0
			sub(/^- */, "", name)
			sub(/ *\(.*/, "", name)
			if (!match($0, /committed=[0-9]+/)) next
			committed = substr($0, RSTART + 10, RLENGTH - 10)
			if (committed + 0 >= 32) categories = categories ", " name " " committed "M"
		}
		END {
			if (total == "") print "not available"
			else print "committed " total "M" categories
		}')"
}

kill_test_jvm() {
	local pid=$1
	local reason=$2
	echo "::error title=Memory monitor::Killing the test JVM: $reason"
	log "killing the test JVM $pid: $reason"
	{
		echo "=== top"
		run_with_timeout 10 top -l 1 -o mem -n 20
		echo "=== vm_stat"
		vm_stat
		echo "=== sysctl"
		sysctl vm.swapusage kern.memorystatus_vm_pressure_level kern.memorystatus_level
		echo "=== df"
		df -h
		echo "=== native memory of the test JVM"
		run_with_timeout 15 "$jcmd" "$pid" VM.native_memory summary scale=MB
		echo "=== heap of the test JVM"
		run_with_timeout 10 "$jcmd" "$pid" GC.heap_info
	} 2>&1 | tee -a "$log_file"
	run_with_timeout 30 "$jcmd" "$pid" Thread.print -l > "$monitor_dir/thread-dump-$pid.txt" 2>&1
	kill -9 "$pid"
	log "test JVM $pid killed, thread dump saved in thread-dump-$pid.txt"
}

monitor() {
	local started=$SECONDS
	local last_log=-$log_interval
	local last_native_memory=-$native_memory_interval
	local critical_samples=0
	local previous_pressure=""
	local killed_pid=""
	local elapsed jvm_pid maven sample pressure disk
	echo "time,elapsed_s,pressure_level,available_pct,free_mb,active_mb,inactive_mb,speculative_mb,wired_mb,compressor_mb,compressed_mb,swapouts,swap_used_mb,swap_total_mb,load_1m,free_disk_mb,test_jvm_pid,test_jvm_rss_mb,test_jvm_threads,maven_rss_mb" > "$samples_file"
	log "runner: $(sysctl -n hw.ncpu) CPUs ($(sysctl -n machdep.cpu.brand_string 2> /dev/null)), $(( $(sysctl -n hw.memsize) / 1048576 ))M of memory, macOS $(sw_vers -productVersion 2> /dev/null); default maximum heap of the test JVM: $("$java" -XX:+PrintFlagsFinal -version 2> /dev/null | awk '$2 == "MaxHeapSize" {printf "%dM", $4 / 1048576}')"
	while :; do
		elapsed=$((SECONDS - started))
		jvm_pid=$(test_jvm_pid)
		maven=$(maven_pid)
		sample="$(date -u +%H:%M:%S),$elapsed,$(system_sample),$jvm_pid,$(rss_mb "$jvm_pid"),$(thread_count "$jvm_pid"),$(rss_mb "$maven")"
		echo "$sample" >> "$samples_file"
		pressure=$(echo "$sample" | cut -d, -f3)
		disk=$(echo "$sample" | cut -d, -f16)
		if [ "$pressure" != "$previous_pressure" ] || [ $((elapsed - last_log)) -ge $log_interval ]; then
			log "$(describe_sample "$sample")"
			previous_pressure=$pressure
			last_log=$elapsed
		fi
		if [ "$pressure" = 4 ]; then
			critical_samples=$((critical_samples + 1))
		else
			critical_samples=0
		fi
		if [ -n "$jvm_pid" ] && [ "$jvm_pid" != "$killed_pid" ]; then
			if [ $critical_samples -ge $critical_samples_before_kill ]; then
				kill_test_jvm "$jvm_pid" "the memory pressure of the runner has been critical for $((critical_samples * sampling_interval)) seconds"
				killed_pid=$jvm_pid
			elif [ -n "$disk" ] && [ "$disk" -lt $minimum_free_disk_mb ]; then
				kill_test_jvm "$jvm_pid" "the runner has only ${disk}M of free disk space"
				killed_pid=$jvm_pid
			elif [ $((elapsed - last_native_memory)) -ge $native_memory_interval ]; then
				native_memory_summary "$jvm_pid"
				last_native_memory=$elapsed
			fi
		fi
		sleep $sampling_interval
	done
}

summarize() {
	local summary
	local highest_pressure
	highest_pressure=$(awk -F, 'NR > 1 && $3 + 0 > highest {highest = $3 + 0} END {print highest + 0}' "$samples_file")
	summary=$(awk -F, -v pressure="$(pressure_name "$highest_pressure")" '
		NR == 1 {next}
		{
			if ($4 != "" && (available == "" || $4 + 0 < available)) available = $4 + 0
			if ($10 + 0 > compressor) compressor = $10 + 0
			if ($13 + 0 > swap) swap = $13 + 0
			if ($16 != "" && (disk == "" || $16 + 0 < disk)) disk = $16 + 0
			if ($18 + 0 > rss) rss = $18 + 0
			if ($19 + 0 > threads) threads = $19 + 0
			if ($20 + 0 > maven) maven = $20 + 0
		}
		END {
			printf "highest memory pressure %s, lowest available memory %s%%, largest compressor %dM, largest swap %dM, lowest free disk %sM, largest RSS of the test JVM %dM, most threads of the test JVM %d, largest RSS of Maven %dM", pressure, available, compressor, swap, disk, rss, threads, maven
		}' "$samples_file")
	log "$summary"
	if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
		echo "Memory monitor: $summary." >> "$GITHUB_STEP_SUMMARY"
	fi
}

monitor &
monitor_pid=$!
"$@"
status=$?
kill "$monitor_pid" > /dev/null 2>&1
wait "$monitor_pid" 2> /dev/null
summarize
exit $status
