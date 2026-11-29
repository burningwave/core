/*
 * This file is part of Burningwave Core.
 *
 * Author: Roberto Gentili
 *
 * Hosted at: https://github.com/burningwave/core
 *
 * --
 *
 * The MIT License (MIT)
 *
 * Copyright (c) 2019 Roberto Gentili
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without
 * limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
 * the Software, and to permit persons to whom the Software is furnished to do so, subject to the following
 * conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial
 * portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO
 * EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN
 * AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE
 * OR OTHER DEALINGS IN THE SOFTWARE.
 */
package org.burningwave.core.concurrent;

import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Synchronizer;
import static org.burningwave.core.assembler.StaticComponentContainer.ThreadHolder;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.function.Consumer;

import org.burningwave.core.Closeable;
import org.burningwave.core.concurrent.QueuedTaskExecutor.TaskAbst;

/**
 * Monitors the tasks of a {@link QueuedTaskExecutor.Group}: a thread checks them periodically and, if configured, logs
 * the information about all the tasks. A task in execution for longer than a minimum time, whose thread is blocked or
 * waiting with the same stack trace in two consecutive checks, is considered probably dead locked: it is logged
 * together with the state of all the threads and, according to the configuration, it is marked as probably dead locked,
 * so that who waits for it stops waiting or receives a {@link TaskStateException}, and its thread is interrupted or
 * stopped.
 * <p>
 * The monitoring of the background executor of the library is configured through the
 * {@code background-executor.all-tasks-monitoring.*} properties.
 */
@SuppressWarnings("deprecation")
public class TasksMonitorer implements Closeable {
	Map<QueuedTaskExecutor.TaskAbst<?, ?>, StackTraceElement[]> waitingTasksAndLastStackTrace;
	QueuedTaskExecutor.Group queuedTasksExecutorGroup;
	TasksMonitorer.Config config;

	TasksMonitorer(QueuedTaskExecutor.Group queuedTasksExecutorGroup, TasksMonitorer.Config config) {
		waitingTasksAndLastStackTrace = new HashMap<>();
		this.queuedTasksExecutorGroup = queuedTasksExecutorGroup;
		this.config = config;
	}

	void checkAndHandleProbableDeadLockedTasks(
		long minimumElapsedTimeToConsiderATaskAsProbablyDeadLocked,
		boolean markAsProbableDeadLocked,
		Consumer<QueuedTaskExecutor.TaskAbst<?, ?>> terminateProbableDeadLockedTasksFunction
	) {
		Iterator<Entry<QueuedTaskExecutor.TaskAbst<?, ?>, StackTraceElement[]>> tasksAndStackTracesIterator = waitingTasksAndLastStackTrace.entrySet().iterator();
		while (tasksAndStackTracesIterator.hasNext()) {
			QueuedTaskExecutor.TaskAbst<?, ?> task = tasksAndStackTracesIterator.next().getKey();
			if(task.hasFinished()) {
				tasksAndStackTracesIterator.remove();
			}
		}
		long currentTime = System.currentTimeMillis();
		for (QueuedTaskExecutor.TaskAbst<?, ?> task : queuedTasksExecutorGroup.getAllTasksInExecution()) {
			Long startTime = task.startTime;
			if (startTime != null && currentTime - startTime > minimumElapsedTimeToConsiderATaskAsProbablyDeadLocked) {
				java.lang.Thread taskThread = task.executor;
				Thread.State threadState = Optional.ofNullable(taskThread).map(java.lang.Thread::getState).orElseGet(() -> null);
				if (taskThread != null &&
				(Thread.State.BLOCKED.equals(threadState) ||
				Thread.State.WAITING.equals(threadState) ||
				Thread.State.TIMED_WAITING.equals(threadState))) {
					StackTraceElement[] previousRegisteredStackTrace = waitingTasksAndLastStackTrace.get(task);
					StackTraceElement[] currentStackTrace = taskThread.getStackTrace();
					if (previousRegisteredStackTrace != null) {
						if (areStrackTracesEquals(previousRegisteredStackTrace, currentStackTrace)) {
							if (!task.hasFinished()) {
								ManagedLoggerRepository.logWarn(
									getClass()::getName,
									"Possible deadlock detected for task:{}",
									task.getInfoAsString()
								);
								if (markAsProbableDeadLocked) {
									task.markAsProbablyDeadLocked();
								}
								if (terminateProbableDeadLockedTasksFunction != null && !task.hasFinished()) {
									ManagedLoggerRepository.logWarn(
										getClass()::getName,
										"Trying to terminate task {}",
										task.hashCode()
									);
									terminateProbableDeadLockedTasksFunction.accept(task);
								}
								if (markAsProbableDeadLocked) {
									task.clear();
									synchronized(task) {
										task.notifyAll();
									}
								}
								ManagedLoggerRepository.logWarn(
									getClass()::getName,
									Synchronizer.getAllThreadsInfoAsString(true)
								);
								Synchronizer.logAllThreadsState(true);
							}
						} else {
							waitingTasksAndLastStackTrace.put(task, currentStackTrace);
						}
					} else {
						waitingTasksAndLastStackTrace.put(task, currentStackTrace);
					}
				}
			}
		}
	}

	private boolean areStrackTracesEquals(StackTraceElement[] stackTraceOne, StackTraceElement[] stackTraceTwo) {
		if (stackTraceOne.length == stackTraceTwo.length) {
			for (int i = 0; i < stackTraceOne.length; i++) {
				if (!stackTraceOne[i].toString().equals(stackTraceTwo[i].toString()) ) {
					return false;
				}
			}
			return true;
		}
		return false;
	}

	private String getName() {
		return Optional.ofNullable(queuedTasksExecutorGroup.name).map(nm -> nm + " - ").orElseGet(() -> "") + "All tasks monitorer";
	}

	/**
	 * Starts the thread that monitors the tasks.
	 *
	 * @return this monitorer
	 */
	public TasksMonitorer start() {
		ManagedLoggerRepository.logInfo(
			() -> this.getClass().getName(),
			"Starting {}", getName()
		);
		ThreadHolder.startLooping(getName(), true, java.lang.Thread.MIN_PRIORITY, thread -> {
			Thread.waitFor(config.getInterval());
			if (thread.isLooping()) {
				if (config.isAllTasksLoggerEnabled()) {
					queuedTasksExecutorGroup.logInfo();
				}
				try {
					checkAndHandleProbableDeadLockedTasks(
						config.getMinimumElapsedTimeToConsiderATaskAsProbablyDeadLocked(),
						config.isMarkAsProablyDeadLockedEnabled(),
						config.getTerminateProablyDeadLockedTasksFunction()
					);
				} catch (Throwable exc) {
					ManagedLoggerRepository.logError(
						() -> this.getClass().getName(),
						"Exception occurred while checking dead locked tasks", exc
					);
				}
			}
		});
		return this;
	}

	/**
	 * Stops the thread that monitors the tasks.
	 */
	public void stop() {
		stop(false);
	}

	/**
	 * Stops the thread that monitors the tasks.
	 *
	 * @param waitThreadToFinish not used: the method does not wait for the thread to finish
	 */
	public void stop(boolean waitThreadToFinish) {
		ManagedLoggerRepository.logInfo(
			() -> this.getClass().getName(),
			"Starting {}", getName()
		);
		ThreadHolder.stop(getName());
	}

	/**
	 * Stops the thread that monitors the tasks and releases the resources of the monitorer.
	 */
	@Override
	public void close() {
		close(false);
	}

	/**
	 * Stops the thread that monitors the tasks and releases the resources of the monitorer.
	 *
	 * @param waitForTasksTermination not used: the method does not wait for the thread to finish
	 */
	public void close(boolean waitForTasksTermination) {
		stop(waitForTasksTermination);
		this.queuedTasksExecutorGroup = null;
		this.waitingTasksAndLastStackTrace.clear();
		this.waitingTasksAndLastStackTrace = null;
	}

	/**
	 * The configuration of a {@link TasksMonitorer}.
	 */
	public static class Config {
		private long interval;
		private long minimumElapsedTimeToConsiderATaskAsProbablyDeadLocked;
		private boolean markAsProbableDeadLocked;
		private Consumer<QueuedTaskExecutor.TaskAbst<?, ?>> terminateProbableDeadLockedTasksFunction;
		private boolean allTasksLoggerEnabled;

		/**
		 * Returns the interval between two checks.
		 *
		 * @return the interval, in milliseconds
		 */
		public long getInterval() {
			return interval;
		}

		/**
		 * Sets the interval between two checks.
		 *
		 * @param interval the interval, in milliseconds
		 * @return this configuration
		 */
		public TasksMonitorer.Config setInterval(long interval) {
			this.interval = interval;
			return this;
		}

		/**
		 * Returns the minimum time of execution after which a task can be considered probably dead locked.
		 *
		 * @return the minimum time, in milliseconds
		 */
		public long getMinimumElapsedTimeToConsiderATaskAsProbablyDeadLocked() {
			return minimumElapsedTimeToConsiderATaskAsProbablyDeadLocked;
		}

		/**
		 * Sets the minimum time of execution after which a task can be considered probably dead locked.
		 *
		 * @param minimumElapsedTimeToConsiderATaskAsProbablyDeadLocked the minimum time, in milliseconds
		 * @return this configuration
		 */
		public TasksMonitorer.Config setMinimumElapsedTimeToConsiderATaskAsProbablyDeadLocked(
				long minimumElapsedTimeToConsiderATaskAsProbablyDeadLocked) {
			this.minimumElapsedTimeToConsiderATaskAsProbablyDeadLocked = minimumElapsedTimeToConsiderATaskAsProbablyDeadLocked;
			return this;
		}

		/**
		 * Tells whether the tasks probably dead locked are marked as such, so that who waits for them stops waiting or
		 * receives a {@link TaskStateException}.
		 *
		 * @return {@code true} if the tasks are marked
		 */
		public boolean isMarkAsProablyDeadLockedEnabled() {
			return markAsProbableDeadLocked;
		}

		/**
		 * Sets, from a policy, whether the tasks probably dead locked are marked as such: they are marked if the policy
		 * contains {@code mark as probable dead locked}, ignoring the case.
		 *
		 * @param policy the policy, such as {@code mark as probable dead locked, interrupt}
		 * @return this configuration
		 */
		public TasksMonitorer.Config setMarkAsProbableDeadLocked(String policy) {
			this.markAsProbableDeadLocked = policy.toLowerCase().contains("mark as probable dead locked");
			return this;
		}

		/**
		 * Tells whether the tasks probably dead locked are terminated.
		 *
		 * @return {@code true} if the tasks are terminated
		 */
		public boolean isTerminateProablyDeadLockedTasksEnabled() {
			return terminateProbableDeadLockedTasksFunction != null;
		}

		/**
		 * Returns the operation that terminates the tasks probably dead locked.
		 *
		 * @return the operation, or {@code null} if the tasks are not terminated
		 */
		public Consumer<QueuedTaskExecutor.TaskAbst<?, ?>> getTerminateProablyDeadLockedTasksFunction() {
			return terminateProbableDeadLockedTasksFunction;
		}

		/**
		 * Sets, from a policy, how the tasks probably dead locked are terminated: if the policy contains
		 * {@code interrupt}, ignoring the case, their threads are interrupted; otherwise, if it contains {@code kill},
		 * they are stopped; otherwise the tasks are not terminated.
		 *
		 * @param policy the policy, such as {@code mark as probable dead locked, interrupt}
		 * @return this configuration
		 */
		public TasksMonitorer.Config setTerminateProbableDeadLockedTasksOperation(String policy) {
			this.terminateProbableDeadLockedTasksFunction = policy.toLowerCase().contains("interrupt") ?
				TaskAbst::interrupt :
					policy.toLowerCase().contains("kill") ?
						TaskAbst::kill :
						null;
			return this;
		}

		/**
		 * Tells whether the information about all the tasks is logged at each check.
		 *
		 * @return {@code true} if the information is logged
		 */
		public boolean isAllTasksLoggerEnabled() {
			return allTasksLoggerEnabled;
		}

		/**
		 * Sets whether the information about all the tasks is logged at each check.
		 *
		 * @param allTasksLoggerEnabled {@code true} to log the information
		 * @return this configuration
		 */
		public TasksMonitorer.Config setAllTasksLoggerEnabled(boolean allTasksLoggerEnabled) {
			this.allTasksLoggerEnabled = allTasksLoggerEnabled;
			return this;
		}
	}
}