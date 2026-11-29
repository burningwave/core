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


import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Methods;
import static org.burningwave.core.assembler.StaticComponentContainer.Objects;
import static org.burningwave.core.assembler.StaticComponentContainer.Strings;
import static org.burningwave.core.assembler.StaticComponentContainer.Synchronizer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.burningwave.core.Closeable;
import org.burningwave.core.Identifiable;
import org.burningwave.core.function.Executor;
import org.burningwave.core.function.ThrowingBiPredicate;
import org.burningwave.core.function.ThrowingConsumer;
import org.burningwave.core.function.ThrowingFunction;
import org.burningwave.core.function.ThrowingRunnable;
import org.burningwave.core.function.ThrowingSupplier;
import org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig;

/**
 * Executes tasks in background: the tasks submitted are put in a queue, from which a launcher thread takes them in
 * order and starts each of them in a thread obtained from a {@link Thread.Supplier}, so that more tasks can be in
 * execution at the same time. The tasks are created with {@code createTask}, for code that does not produce a value,
 * and with {@code createProducerTask}, for code that produces a value, and they are executed only after their
 * {@link TaskAbst#submit() submit}.
 * <p>
 * The background executor of the library is a {@link Group} of executors with different priorities, supplied by
 * {@link org.burningwave.core.assembler.StaticComponentContainer#BackgroundExecutor}. For example:
 * <pre>{@code
 * QueuedTaskExecutor.ProducerTask<Long> task = BackgroundExecutor.createProducerTask(
 *     () -> computeTheValue()
 * ).submit();
 * Long value = task.join();
 * }</pre>
 */
@SuppressWarnings({"unchecked", "resource"})
public class QueuedTaskExecutor implements Closeable {
	private final static Map<String, TaskAbst<?,?>> runOnlyOnceTasks;
	private final static Map<java.lang.Thread, Collection<TaskAbst<?,?>>> taskCreatorThreadsForChildTasks;
	Map<TaskAbst<?, ?>, TaskAbst<?, ?>> tasksInExecution;
	Thread.Supplier threadSupplier;
	String name;
	java.lang.Thread tasksLauncher;
	List<TaskAbst<?, ?>> tasksQueue;
	volatile Boolean supended;
	volatile int defaultPriority;
	long executedTasksCount;
	volatile long executorsIndex;
	boolean isDaemon;
	Boolean terminated;
	volatile boolean discardingTasks;
	Runnable initializer;
	boolean taskCreationTrackingEnabled;
	Object resumeCallerMutex;
	Object executingFinishedWaiterMutex;
	Object suspensionCallerMutex;
	Object executableCollectionFillerMutex;
	Object terminatingMutex;

	static {
		runOnlyOnceTasks = new ConcurrentHashMap<>();
		taskCreatorThreadsForChildTasks = new ConcurrentHashMap<>();
	}

	QueuedTaskExecutor(String name, Thread.Supplier threadSupplier, int defaultPriority, boolean isDaemon) {
		initializer = () -> {
			this.threadSupplier = threadSupplier;
			tasksQueue = new CopyOnWriteArrayList<TaskAbst<?, ?>>() {
				private static final long serialVersionUID = -176528742161426076L;
				int min = 1500;
				int max = 2000;

				@Override
				public boolean add(TaskAbst<?, ?> e) {
					while (size() > max) {
						synchronized(this) {
							try {
								wait();
							} catch (Throwable exc) {
								org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
							}
						}
					}
					return super.add(e);
				}

				@Override
				public boolean remove(Object task) {
					boolean removed;
					int size;
					if ((removed = super.remove(task)) && ((size = size()) > min) && (size < max)) {
						//ManagedLoggerRepository.logInfo(getClass()::getName, "Collection size: {}", size);
						synchronized(this) {
							this.notifyAll();
						}
					}
					return removed;
				}

			};

			tasksInExecution = new ConcurrentHashMap<TaskAbst<?, ?>, TaskAbst<?, ?>>() ;
			this.resumeCallerMutex = new Object();
			this.executingFinishedWaiterMutex = new Object();
			this.suspensionCallerMutex = new Object();
			this.executableCollectionFillerMutex = new Object();
			this.terminatingMutex = new Object();
			this.name = name;
			this.defaultPriority = defaultPriority;
			this.isDaemon = isDaemon;
			init0();
		};
		init();
	}

	void init() {
		initializer.run();
	}

	void init0() {
		supended = Boolean.FALSE;
		terminated = Boolean.FALSE;
		executedTasksCount = 0;
		tasksLauncher = threadSupplier.createDetachedThread().setExecutable(thread -> {
			while (!terminated) {
				if (checkAndNotifySuspension()) {
					continue;
				}
				if (!tasksQueue.isEmpty()) {
					Iterator<TaskAbst<?, ?>> taskIterator = tasksQueue.iterator();
					while (taskIterator.hasNext()) {
						if (checkAndNotifySuspension() || terminated) {
							break;
						}
						TaskAbst<?, ?> task = taskIterator.next();
						synchronized (task) {
							if (!tasksQueue.remove(task)) {
								continue;
							}
							tasksInExecution.put(task, task);
						}
						task.setExecutor(threadSupplier.getOrCreateThread()).start();
					}
				} else {
					synchronized(executableCollectionFillerMutex) {
						if (tasksQueue.isEmpty()) {
							try {
								synchronized(executingFinishedWaiterMutex) {
									executingFinishedWaiterMutex.notifyAll();
								}
								if (!supended) {
									executableCollectionFillerMutex.wait();
								}
							} catch (InterruptedException exc) {
								ManagedLoggerRepository.logError(getClass()::getName, exc);
							}
						}
					}
				}
			}
			synchronized(terminatingMutex) {
				tasksLauncher = null;
				terminatingMutex.notifyAll();
			}
		});
		tasksLauncher.setName(name + " launcher");
		tasksLauncher.setPriority(this.defaultPriority);
		tasksLauncher.setDaemon(isDaemon);
		tasksLauncher.start();
	}

	private boolean checkAndNotifySuspension() {
		if (supended) {
			synchronized(resumeCallerMutex) {
				synchronized (suspensionCallerMutex) {
					suspensionCallerMutex.notifyAll();
				}
				try {
					if (supended) {
						resumeCallerMutex.wait();
					}
					return true;
				} catch (InterruptedException exc) {
					ManagedLoggerRepository.logError(getClass()::getName, exc);
				}
			}
		}
		return false;
	}

	/**
	 * Creates an executor whose launcher thread is not a daemon thread.
	 *
	 * @param executorName the name of the executor, used in the names of its threads
	 * @param threadSupplier the supplier of the threads that execute the tasks
	 * @param initialPriority the default priority of the tasks and of the launcher thread
	 * @return the new executor
	 */
	public static QueuedTaskExecutor create(String executorName, Thread.Supplier threadSupplier, int initialPriority) {
		return create(executorName, threadSupplier, initialPriority, false, false);
	}

	/**
	 * Creates an executor.
	 *
	 * @param executorName the name of the executor, used in the names of its threads
	 * @param threadSupplier the supplier of the threads that execute the tasks
	 * @param initialPriority the default priority of the tasks and of the launcher thread
	 * @param daemon {@code true} if the launcher thread is a daemon thread
	 * @param undestroyable {@code true} if the executor can be shut down only from the class that created it: the calls
	 * from the other classes are ignored
	 * @return the new executor
	 */
	public static QueuedTaskExecutor create(String executorName, Thread.Supplier threadSupplier, int initialPriority, boolean daemon, boolean undestroyable) {
		if (undestroyable) {
			return new QueuedTaskExecutor(executorName, threadSupplier, initialPriority, daemon) {
				StackTraceElement[] stackTraceOnCreation = Thread.currentThread().getStackTrace();
				@Override
				public boolean shutDown(boolean waitForTasksTermination) {
					if (Methods.retrieveExternalCallerInfo().getClassName().equals(Methods.retrieveExternalCallerInfo(stackTraceOnCreation).getClassName())) {
						return super.shutDown(waitForTasksTermination);
					}
					return false;
				}

			};
		} else {
			return new QueuedTaskExecutor(executorName, threadSupplier, initialPriority, daemon);
		}
	}

	/**
	 * Enables or disables the recording of where the tasks created afterwards are created, which appears in the
	 * information and in the logs of the tasks.
	 *
	 * @param flag {@code true} to record where the tasks are created
	 * @return this executor
	 */
	public QueuedTaskExecutor setTasksCreationTrackingFlag(boolean flag) {
		this.taskCreationTrackingEnabled = flag;
		return this;
	}

	/**
	 * Creates a task that produces a value, with the default priority of this executor: the task is executed after it
	 * is submitted.
	 *
	 * @param <T> the type of the value
	 * @param executable the code that produces the value
	 * @return the new task
	 */
	public <T> ProducerTask<T> createProducerTask(ThrowingSupplier<T, ? extends Throwable> executable) {
		return createProducerTask(task -> executable.get());
	}

	/**
	 * Creates a task that produces a value, with the default priority of this executor: the task is executed after it
	 * is submitted.
	 *
	 * @param <T> the type of the value
	 * @param executable the code that produces the value, which receives the task
	 * @return the new task
	 */
	public <T> ProducerTask<T> createProducerTask(ThrowingFunction<ProducerTask<T>, T, ? extends Throwable> executable) {
		Function<ThrowingFunction<ProducerTask<T>, T, ? extends Throwable>, ProducerTask<T>> taskCreator = getProducerTaskSupplier();
		ProducerTask<T> task = taskCreator.apply(executable);
		task.priority = this.defaultPriority;
		return task;
	}

	<T> Function<ThrowingFunction<ProducerTask<T>, T, ? extends Throwable>, ProducerTask<T>> getProducerTaskSupplier() {
		return executable -> new ProducerTask<T>(executable, taskCreationTrackingEnabled) {

			@Override
			QueuedTaskExecutor getQueuedTasksExecutor() {
				return QueuedTaskExecutor.this;
			}

			@Override
			QueuedTaskExecutor retrieveQueuedTasksExecutorOf(java.lang.Thread thread) {
				return QueuedTaskExecutor.this;
			}

		};
	}

	/**
	 * Creates a task, with the default priority of this executor: the task is executed after it is submitted.
	 *
	 * @param executable the code to execute
	 * @return the new task
	 */
	public Task createTask(ThrowingRunnable<? extends Throwable> executable) {
		return createTask(task -> executable.run());
	}

	/**
	 * Creates a task, with the default priority of this executor: the task is executed after it is submitted.
	 *
	 * @param executable the code to execute, which receives the task
	 * @return the new task
	 */
	public Task createTask(ThrowingConsumer<QueuedTaskExecutor.Task, ? extends Throwable> executable) {
		Task task = getTaskSupplier().apply(executable);
		task.priority = this.defaultPriority;
		return task;
	}

	<T> Function<ThrowingConsumer<QueuedTaskExecutor.Task, ? extends Throwable>, Task> getTaskSupplier() {
		return executable -> new Task(executable, taskCreationTrackingEnabled) {

			@Override
			QueuedTaskExecutor getQueuedTasksExecutor() {
				return QueuedTaskExecutor.this;
			}

			@Override
			QueuedTaskExecutor retrieveQueuedTasksExecutorOf(java.lang.Thread thread) {
				return QueuedTaskExecutor.this;
			}

		};
	}

	<E, T extends TaskAbst<E, T>> T addToQueue(T task, boolean skipCheck) {
		Object[] canBeExecutedBag = null;
		if (skipCheck || (Boolean)(canBeExecutedBag = canBeExecuted(task))[1]) {
			if (discardingTasks) {
				discard(task);
				return task;
			}
			try {
				task.creator = java.lang.Thread.currentThread();
				Synchronizer.execute(Objects.getId(task.creator), () -> {
					Collection<TaskAbst<?,?>> childrenTask = taskCreatorThreadsForChildTasks.computeIfAbsent(task.creator, key -> ConcurrentHashMap.newKeySet());
					childrenTask.add(task);
				});
				tasksQueue.add(task);
				synchronized(executableCollectionFillerMutex) {
					executableCollectionFillerMutex.notifyAll();
				}
			} catch (Throwable exc) {
				ManagedLoggerRepository.logError(getClass()::getName, exc);
			}
			if (discardingTasks) {
				discard(task);
			}
		}
		return canBeExecutedBag != null ? (T)canBeExecutedBag[0] : task;
	}

	private void discard(TaskAbst<?, ?> task) {
		synchronized (task) {
			if (task.isStarted() || task.aborted) {
				return;
			}
			task.aborted = true;
			task.notifyAll();
		}
		if (task.runOnlyOnce) {
			runOnlyOnceTasks.remove(task.id, task);
		}
	}

	<E, T extends TaskAbst<E, T>> Object[] canBeExecuted(T task) {
		Object[] bag = {task, true};
		if (task.runOnlyOnce) {
			bag[1] =(!task.hasBeenExecutedChecker.get() &&
				Optional.ofNullable(runOnlyOnceTasks.putIfAbsent(
					task.id, task
				)).map(taskk -> {
					bag[0] = taskk;
					return false;
				}).orElseGet(() -> true)
			);
		}
		return bag;
	}

	/**
	 * Waits for the tasks in execution and then for a task to finish, giving the threads that execute them the priority
	 * of the current thread.
	 *
	 * @param <E> the type of the code executed by the task
	 * @param <T> the type of the task
	 * @param task the task
	 * @return this executor
	 */
	public <E, T extends TaskAbst<E, T>> QueuedTaskExecutor waitFor(T task) {
		return waitFor(task, java.lang.Thread.currentThread().getPriority(), false);
	}

	/**
	 * Waits for the tasks in execution and then for a task to finish, giving the threads that execute them the priority
	 * of the current thread.
	 *
	 * @param <E> the type of the code executed by the task
	 * @param <T> the type of the task
	 * @param task the task
	 * @param ignoreDeadLocked {@code true} to stop waiting for a task that is probably dead locked, instead of throwing
	 * a {@link TaskStateException}
	 * @return this executor
	 */
	public <E, T extends TaskAbst<E, T>> QueuedTaskExecutor waitFor(T task, boolean ignoreDeadLocked) {
		return waitFor(task, java.lang.Thread.currentThread().getPriority(), ignoreDeadLocked);
	}

	/**
	 * Waits for the tasks in execution and then for a task to finish, giving the threads that execute them a priority.
	 *
	 * @param <E> the type of the code executed by the task
	 * @param <T> the type of the task
	 * @param task the task
	 * @param priority the priority to give to the threads
	 * @param ignoreDeadLocked {@code true} to stop waiting for a task that is probably dead locked, instead of throwing
	 * a {@link TaskStateException}
	 * @return this executor
	 */
	public <E, T extends TaskAbst<E, T>> QueuedTaskExecutor waitFor(T task, int priority, boolean ignoreDeadLocked) {
		changePriorityToAllTaskBeforeAndWaitThem(task, priority, ignoreDeadLocked);
		task.waitForFinish(ignoreDeadLocked, false);
		return this;
	}

	/**
	 * Waits for the tasks in the queue to be launched and for the tasks in execution to finish, giving their threads
	 * the priority of the current thread.
	 *
	 * @return this executor
	 */
	public QueuedTaskExecutor waitForTasksEnding() {
		return waitForTasksEnding(java.lang.Thread.currentThread().getPriority(), false);
	}

	/**
	 * Aborts a task that has not started yet, removing it from the queue: a task that runs only once is aborted
	 * together with the queued task with the same id.
	 *
	 * @param <E> the type of the code executed by the task
	 * @param <T> the type of the task
	 * @param task the task
	 * @return {@code true} if the task has been aborted
	 */
	public <E, T extends TaskAbst<E, T>> boolean abort(T task) {
		synchronized (task) {
			if (!task.isSubmitted()) {
				task.aborted = true;
				task.clear();
			}
		}
		if (!task.isStarted()) {
			if (task.runOnlyOnce) {
				for (TaskAbst<?, ?> queuedTask : tasksQueue) {
					if (task.id.equals(queuedTask.id)) {
						synchronized (queuedTask) {
							if (tasksQueue.remove(queuedTask)) {
								if (!queuedTask.isStarted()) {
									task.aborted = queuedTask.aborted = true;
									queuedTask.clear();
									task.clear();
									queuedTask.notifyAll();
									synchronized(task) {
										task.notifyAll();
									}
									return task.aborted;
								}
							}
						}
					}
				}
				return task.aborted;
			}
			synchronized (task) {
				if (task.aborted = tasksQueue.remove(task)) {
					task.notifyAll();
					task.clear();
					return task.aborted;
				}
			}
		}
		return task.aborted;
	}

	/**
	 * Aborts a task that has not started yet or, if it is in execution, interrupts its thread, together with the tasks
	 * created by that thread.
	 *
	 * @param <E> the type of the code executed by the task
	 * @param <T> the type of the task
	 * @param task the task
	 * @return {@code true} if the task has been aborted or terminated before completing its execution
	 */
	public <E, T extends TaskAbst<E, T>> boolean interrupt(T task) {
		return terminate(task, Thread::interrupt, TaskAbst::interrupt, true);
	}

	/**
	 * Aborts a task that has not started yet or, if it is in execution, stops its thread with {@link Thread#kill()},
	 * together with the tasks created by that thread.
	 *
	 * @param <E> the type of the code executed by the task
	 * @param <T> the type of the task
	 * @param task the task
	 * @return {@code true} if the task has been aborted or terminated before completing its execution
	 * @deprecated stopping a thread is inherently unsafe, and from Java 20 the thread is only interrupted: use
	 * {@link #interrupt(TaskAbst)}
	 */
	@Deprecated/*(since="12.60.0")*/
	public <E, T extends TaskAbst<E, T>> boolean kill(T task) {
		return terminate(task, Thread::kill, TaskAbst::kill, true);
	}

	/**
	 * Aborts a task that has not started yet or, if it is in execution, interrupts its thread and, if requested, the
	 * tasks created by that thread.
	 *
	 * @param <E> the type of the code executed by the task
	 * @param <T> the type of the task
	 * @param task the task
	 * @param terminateChildren {@code true} to interrupt also the tasks created by the thread of the task
	 * @return {@code true} if the task has been aborted or terminated before completing its execution
	 */
	public <E, T extends TaskAbst<E, T>> boolean interrupt(T task, boolean terminateChildren) {
		return terminate(task, Thread::interrupt, TaskAbst::interrupt, terminateChildren);
	}

	/**
	 * Aborts a task that has not started yet or, if it is in execution, stops its thread with {@link Thread#kill()}
	 * and, if requested, the tasks created by that thread.
	 *
	 * @param <E> the type of the code executed by the task
	 * @param <T> the type of the task
	 * @param task the task
	 * @param terminateChildren {@code true} to stop also the tasks created by the thread of the task
	 * @return {@code true} if the task has been aborted or terminated before completing its execution
	 * @deprecated stopping a thread is inherently unsafe, and from Java 20 the thread is only interrupted: use
	 * {@link #interrupt(TaskAbst, boolean)}
	 */
	@Deprecated/*(since="12.60.0")*/
	public <E, T extends TaskAbst<E, T>> boolean kill(T task, boolean terminateChildren) {
		return terminate(task, Thread::kill, TaskAbst::kill, terminateChildren);
	}

	private <E, T extends TaskAbst<E, T>> boolean terminate(
		T task,
		Consumer<Thread> terminateOperation,
		Consumer<TaskAbst<?,?>> childTerminateOperation,
		boolean terminateChildren
	) {
		if (abort(task)) {
			return task.aborted;
		}
		if (!task.runOnlyOnce) {
			if (tasksInExecution.remove(task) != null) {
				task.aborted = true;
				Thread taskThread = task.executor;
				if (taskThread != null) {
					terminateOperation.accept(taskThread);
					task.executorOrTerminatedExecutorFlag = taskThread;
					taskThread.setPriority(java.lang.Thread.MIN_PRIORITY);
					if (terminateChildren) {
						terminateChildren(childTerminateOperation, taskThread);
					}
					task.aborted = !task.executed;
				}
				task.clear();
				synchronized(task) {
					task.notifyAll();
				}
			}
		} else {
			for (TaskAbst<?, ?> queuedTask : tasksInExecution.keySet()) {
				if (task.id.equals(queuedTask.id)) {
					synchronized (queuedTask) {
						if (tasksInExecution.remove(queuedTask) != null) {
							task.aborted = queuedTask.aborted = true;
							Thread queuedTaskThread = queuedTask.executor;
							if (queuedTaskThread != null) {
								terminateOperation.accept(queuedTaskThread);
								task.executorOrTerminatedExecutorFlag = queuedTaskThread;
								queuedTask.executorOrTerminatedExecutorFlag = queuedTaskThread;
								queuedTaskThread.setPriority(java.lang.Thread.MIN_PRIORITY);
								if (terminateChildren) {
									terminateChildren(childTerminateOperation, queuedTaskThread);
								}
								task.aborted = queuedTask.aborted = !task.executed;
							}
							queuedTask.clear();
							task.clear();
							queuedTask.notifyAll();
							synchronized(task) {
								task.notifyAll();
							}
							return task.aborted;
						}
					}
				}
			}
		}
		return task.aborted;
	}

	private void terminateChildren(Consumer<TaskAbst<?, ?>> childTerminateOperation, Thread taskThread) {
		Collection<TaskAbst<?,?>> childTasks = taskCreatorThreadsForChildTasks.get(taskThread);
		if (childTasks != null) {
			for (TaskAbst<?,?> childTask : childTasks) {
				childTerminateOperation.accept(childTask);
			}
		}
	}

	/**
	 * Waits for the tasks in the queue to be launched and for the tasks in execution to finish, giving their threads a
	 * priority: if requested, it waits again as long as new tasks are added.
	 *
	 * @param priority the priority to give to the threads
	 * @param waitForNewAddedTasks {@code true} to wait also for the tasks added during the waiting
	 * @param ignoreDeadLocked {@code true} to stop waiting for a task that is probably dead locked, instead of throwing
	 * a {@link TaskStateException}
	 * @return this executor
	 */
	public QueuedTaskExecutor waitForTasksEnding(int priority, boolean waitForNewAddedTasks, boolean ignoreDeadLocked) {
		waitForTasksEnding(priority, ignoreDeadLocked);
		if (waitForNewAddedTasks) {
			while (!tasksInExecution.isEmpty() || !tasksQueue.isEmpty()) {
				waitForTasksEnding(priority, ignoreDeadLocked);
			}
		}
		return this;
	}

	/**
	 * Waits for the tasks in the queue to be launched and for the tasks in execution to finish, giving their threads a
	 * priority.
	 *
	 * @param priority the priority to give to the threads
	 * @param ignoreDeadLocked {@code true} to stop waiting for a task that is probably dead locked, instead of throwing
	 * a {@link TaskStateException}
	 * @return this executor
	 */
	public QueuedTaskExecutor waitForTasksEnding(int priority, boolean ignoreDeadLocked) {
		tasksLauncher.setPriority(priority);
		tasksQueue.stream().forEach(executable -> executable.changePriority(priority));
		if (!tasksQueue.isEmpty()) {
			synchronized(executingFinishedWaiterMutex) {
				if (!tasksQueue.isEmpty()) {
					try {
						executingFinishedWaiterMutex.wait();
					} catch (InterruptedException exc) {
						ManagedLoggerRepository.logError(getClass()::getName, exc);
					}
				}
			}
		}
		waitForTasksInExecutionEnding(priority, ignoreDeadLocked);
		tasksLauncher.setPriority(this.defaultPriority);
		return this;
	}

	/**
	 * Changes the default priority of the executor, which is also given to the launcher thread and to the tasks in the
	 * queue.
	 *
	 * @param priority the new priority
	 * @return this executor
	 */
	public QueuedTaskExecutor changePriority(int priority) {
		this.defaultPriority = priority;
		tasksLauncher.setPriority(priority);
		tasksQueue.stream().forEach(executable -> executable.changePriority(priority));
		return this;
	}

	/**
	 * Suspends the launching of the tasks, after waiting for the tasks in execution to finish, giving their threads the
	 * priority of the current thread: if requested immediately, no other task is launched, otherwise the launching is
	 * suspended only after the tasks already in the queue have been executed, so that the tasks submitted in the
	 * meantime, such as the ones those tasks wait for, are launched too. If the launching is already suspended, it only
	 * waits for the tasks in execution.
	 *
	 * @param immediately {@code true} to suspend the launching without launching the tasks already in the queue
	 * @param ignoreDeadLocked {@code true} to stop waiting for a task that is probably dead locked, instead of throwing
	 * a {@link TaskStateException}
	 * @return this executor
	 */
	public QueuedTaskExecutor suspend(boolean immediately, boolean ignoreDeadLocked) {
		return suspend0(immediately, java.lang.Thread.currentThread().getPriority(), ignoreDeadLocked);
	}

	/**
	 * Suspends the launching of the tasks, after waiting for the tasks in execution to finish, giving their threads a
	 * priority: if requested immediately, no other task is launched, otherwise the launching is suspended only after the
	 * tasks already in the queue have been executed, so that the tasks submitted in the meantime, such as the ones those
	 * tasks wait for, are launched too. If the launching is already suspended, it only waits for the tasks in execution.
	 *
	 * @param immediately {@code true} to suspend the launching without launching the tasks already in the queue
	 * @param priority the priority to give to the threads
	 * @param ignoreDeadLocked {@code true} to stop waiting for a task that is probably dead locked, instead of throwing
	 * a {@link TaskStateException}
	 * @return this executor
	 */
	public QueuedTaskExecutor suspend(boolean immediately, int priority, boolean ignoreDeadLocked) {
		return suspend0(immediately, priority, ignoreDeadLocked);
	}

	QueuedTaskExecutor suspend0(boolean immediately, int priority, boolean ignoreDeadLocked) {
		tasksLauncher.setPriority(priority);
		if (immediately) {
			synchronized (suspensionCallerMutex) {
				if (!supended) {
					supended = Boolean.TRUE;
					try {
						synchronized(executableCollectionFillerMutex) {
							if (this.tasksLauncher.getState().equals(Thread.State.WAITING)) {
								executableCollectionFillerMutex.notifyAll();
							}
						}
						suspensionCallerMutex.wait();
					} catch (InterruptedException exc) {
						ManagedLoggerRepository.logError(getClass()::getName, exc);
					}
				}
			}
			waitForTasksInExecutionEnding(priority, ignoreDeadLocked);
		} else {
			waitForTasksInExecutionEnding(priority, ignoreDeadLocked);
			if (!supended) {
				for (TaskAbst<?, ?> task : tasksQueue) {
					task.waitForFinish(ignoreDeadLocked, false);
				}
				suspend0(true, priority, ignoreDeadLocked);
			}
		}
		tasksLauncher.setPriority(this.defaultPriority);
		return this;
	}

	void waitForTasksInExecutionEnding(int priority, boolean ignoreDeadLocked) {
		tasksInExecution.keySet().stream().forEach(task -> {
			Thread taskExecutor = task.executor;
			if (taskExecutor != null) {
				taskExecutor.setPriority(priority);
			}
			task.waitForFinish(ignoreDeadLocked, false);
		});
	}

	<E, T extends TaskAbst<E, T>> void changePriorityToAllTaskBeforeAndWaitThem(T task, int priority, boolean ignoreDeadLocked) {
		int taskIndex = tasksQueue.indexOf(task);
		if (taskIndex != -1) {
			Iterator<TaskAbst<?, ?>> taskIterator = tasksQueue.iterator();
			int idx = 0;
			while (taskIterator.hasNext()) {
				TaskAbst<?, ?> currentIterated = taskIterator.next();
				if (idx < taskIndex) {
					if (currentIterated != task) {
						task.changePriority(priority);
					} else {
						break;
					}
				}
				idx++;
			}
		}
		waitForTasksInExecutionEnding(priority, ignoreDeadLocked);
	}

	/**
	 * Resumes the launching of the tasks after a suspension.
	 *
	 * @return this executor
	 */
	public QueuedTaskExecutor resumeFromSuspension() {
		synchronized(resumeCallerMutex) {
			try {
				supended = Boolean.FALSE;
				resumeCallerMutex.notifyAll();
			} catch (Throwable exc) {
				ManagedLoggerRepository.logError(getClass()::getName, exc);
			}
		}
		return this;
	}

	/**
	 * Shuts down the executor: it suspends it, after the tasks in the queue have been executed if requested, otherwise
	 * at once, then it discards the tasks not launched, waits for the launcher thread to end and releases the
	 * resources. When the tasks in the queue are not executed, the tasks not launched and the tasks submitted
	 * afterwards are marked as aborted before waiting for the tasks in execution, so that the threads waiting for them,
	 * such as a task in execution waiting for a task it has submitted, stop waiting.
	 *
	 * @param waitForTasksTermination {@code true} to execute the tasks in the queue before shutting down
	 * @return {@code true} if the executor has been shut down, {@code false} if it can be shut down only from the class
	 * that created it
	 */
	public boolean shutDown(boolean waitForTasksTermination) {
		Collection<TaskAbst<?, ?>> executables = this.tasksQueue;
		if (waitForTasksTermination) {
			suspend(false, true);
		} else {
			discardingTasks = true;
			executables.forEach(this::discard);
			suspend(true, true);
		}
		this.terminated = Boolean.TRUE;
		logStatus();
		executables.clear();
		tasksInExecution.clear();
		resumeFromSuspension();
		if (tasksLauncher != null) {
			synchronized (terminatingMutex) {
				if (tasksLauncher != null) {
					try {
						terminatingMutex.wait();
					} catch (InterruptedException exc) {
						ManagedLoggerRepository.logError(getClass()::getName, exc);
					}
				}
			}
		}
		closeResources();
		return true;
	}

	/**
	 * Logs the number of tasks launched and the code of the tasks in the queue or in execution.
	 */
	public void logStatus() {
		List<TaskAbst<?, ?>> tasks = new ArrayList<>(tasksQueue);
		tasks.addAll(this.tasksInExecution.keySet());
		logStatus(this.executedTasksCount, tasks);
	}

	private void logStatus(Long executedTasksCount, Collection<TaskAbst<?, ?>> executables) {
		Collection<String> executablesLog = executables.stream().map(task -> {
			Object executable = task.executable;
			if (executable != null) {
				return "\t" + executable;
			}
			return null;
		}).filter(threadInfo -> threadInfo != null).collect(Collectors.toList());
		StringBuffer log = new StringBuffer(this.tasksLauncher.getName() + " - launched tasks: ")
			.append(executedTasksCount).append(", not launched tasks: ")
			.append(executablesLog.size());

		if (executablesLog.size() > 0) {
			log.append(":\n\t")
			.append(String.join("\n\t", executablesLog));
		}
		ManagedLoggerRepository.logInfo(getClass()::getName, log.toString());
	}

	/**
	 * Returns the information about the tasks in the queue and about the tasks in execution.
	 *
	 * @return the information, or an empty string if there are no tasks
	 */
	public String getInfoAsString() {
		StringBuffer log = new StringBuffer("");
		Collection<TaskAbst<?, ?>> tasksQueue = this.tasksQueue;
		if (!tasksQueue.isEmpty()) {
			log.append("\n\n");
			log.append(Strings.compile("{} - Tasks to be executed:", tasksLauncher));
			for (TaskAbst<?,?> task : tasksQueue) {
				log.append("\n" + task.getInfoAsString());
			}
		}
		tasksQueue = this.tasksInExecution.keySet();
		if (!tasksQueue.isEmpty()) {
			log.append("\n\n");
			log.append(Strings.compile("{} - Tasks in execution:", tasksLauncher));
			for (TaskAbst<?,?> task : tasksQueue) {
				log.append("\n" + task.getInfoAsString());
			}
		}
		return log.toString();
	}

	/**
	 * Logs the information about the tasks in the queue and about the tasks in execution, if there are tasks.
	 */
	public void logInfo() {
		String message = getInfoAsString();
		if (!message.isEmpty()) {
			ManagedLoggerRepository.logInfo(getClass()::getName, message);
		}
	}

	/**
	 * Shuts down the executor after executing the tasks in the queue, as {@link #shutDown(boolean) shutDown(true)}
	 * does.
	 */
	@Override
	public void close() {
		shutDown(true);
	}

	void closeResources() {
		//queueConsumer = null;
		threadSupplier = null;
		tasksQueue = null;
		tasksInExecution = null;
		initializer = null;
		terminated = null;
		supended = null;
		resumeCallerMutex = null;
		executingFinishedWaiterMutex = null;
		suspensionCallerMutex = null;
		executableCollectionFillerMutex = null;
		ManagedLoggerRepository.logInfo(getClass()::getName, "All resources of '{}' have been closed", name);
		name = null;
	}

	/**
	 * The common part of the tasks: it tracks the state of a task, which is submitted, started and finished, or
	 * aborted, and offers the methods to wait for it.
	 *
	 * @param <E> the type of the code executed by the task
	 * @param <T> the type of the task
	 */
	public static abstract class TaskAbst<E, T extends TaskAbst<E, T>> {

		String name;
		StackTraceElement[] stackTraceOnCreation;
		List<StackTraceElement> creatorInfos;
		Supplier<Boolean> hasBeenExecutedChecker;
		volatile boolean probablyDeadLocked;
		volatile boolean runOnlyOnce;
		volatile String id;
		volatile int priority;
		volatile Long startTime;
		volatile boolean submitted;
		volatile boolean aborted;
		volatile boolean finished;
		volatile boolean executed;
		boolean exceptionHandled;
		volatile E executable;
		java.lang.Thread creator;
		Thread executor;
		Object executorOrTerminatedExecutorFlag;
		Throwable exc;
		ThrowingBiPredicate<T, Throwable, Throwable> exceptionHandler;
		QueuedTaskExecutor queuedTasksExecutor;

		/**
		 * Creates a task.
		 *
		 * @param executable the code to execute
		 * @param creationTracking {@code true} to record where the task is created
		 * @throws NullExecutableException if the code to execute is {@code null}
		 */
		public TaskAbst(E executable, boolean creationTracking) {
			if (executable == null) {
				throw new NullExecutableException("executable could not be null");
			}
			this.executable = executable;
			if (creationTracking) {
				stackTraceOnCreation = java.lang.Thread.currentThread().getStackTrace();
			}
		}

		T start() {
			executor.start();
			return (T)this;
		}

		/**
		 * Returns where the task was created, without the frames of the executor: they are recorded only if the
		 * tracking of the creation was enabled when the task was created.
		 *
		 * @return the frames of the creation, or {@code null}, with a warning in the log, if they have not been
		 * recorded
		 */
		public List<StackTraceElement> getCreatorInfos() {
			if (this.creatorInfos == null) {
				if (stackTraceOnCreation != null) {
					this.creatorInfos = Collections.unmodifiableList(
						Methods.retrieveExternalCallersInfo(
							this.stackTraceOnCreation,
							(clientMethodSTE, currentIteratedSTE) -> !currentIteratedSTE.getClassName().startsWith(QueuedTaskExecutor.class.getName()),
							-1
						)
					);
				} else {
					ManagedLoggerRepository.logWarn(getClass()::getName, "Tasks creation tracking was disabled when {} was created", this);
				}
			}
			return creatorInfos;
		}

		/**
		 * Returns the time at which the execution of the task started.
		 *
		 * @return the time in milliseconds, or {@code null} if the task has not started
		 */
		public Long getStartTime() {
			return startTime;
		}

		/**
		 * Sets the name of the task, used in the name of the thread that executes it.
		 *
		 * @param name the name
		 * @return this task
		 */
		public T setName(String name) {
			this.name = name;
			return (T)this;
		}

		/**
		 * Sets the handler of the exceptions thrown by the code of the task: it receives the task and the exception and
		 * returns {@code true} if it handles the exception, which in that case is not logged and does not abort the
		 * task.
		 *
		 * @param exceptionHandler the handler
		 * @return this task
		 */
		public T setExceptionHandler(ThrowingBiPredicate<T, Throwable, Throwable> exceptionHandler) {
			this.exceptionHandler = exceptionHandler;
			return (T)this;
		}

		/**
		 * Tells whether the execution of the task has started.
		 *
		 * @return {@code true} if the task has started
		 */
		public boolean isStarted() {
			return startTime != null;
		}

		/**
		 * Tells whether the task has finished, also with an exception.
		 *
		 * @return {@code true} if the task has finished
		 */
		public boolean hasFinished() {
			return finished;
		}

		/**
		 * Makes the task run only once among the tasks with the same id: when it is submitted, it is not queued if the
		 * checker says that its code has already been executed, or if a task with the same id is queued or in
		 * execution, in which case {@link #submit()} returns that task.
		 *
		 * @param id the id shared by the tasks that must run only once
		 * @param hasBeenExecutedChecker the supplier that tells whether the code has already been executed
		 * @return this task
		 * @throws TaskStateException if the task has already been submitted
		 */
		public T runOnlyOnce(String id, Supplier<Boolean> hasBeenExecutedChecker) {
			if (isSubmitted()) {
				throw new TaskStateException(this, "is submitted");
			}
			runOnlyOnce = true;
			this.id = id;
			this.hasBeenExecutedChecker = hasBeenExecutedChecker;
			return (T)this;
		}

		/**
		 * Tells whether the task has been aborted without being executed, and its thread, if any, is no longer alive.
		 *
		 * @return {@code true} if the task has been aborted
		 */
		public boolean isAborted() {
			Thread executor = this.executor;
			return aborted && !executed && ((executor == null) || !executor.isAlive());
		}

		private boolean isExecutorTerminated() {
			Object executorOrTerminatedExecutorFlag = this.executorOrTerminatedExecutorFlag;
			if (executorOrTerminatedExecutorFlag instanceof Boolean) {
				return(Boolean)executorOrTerminatedExecutorFlag;
			}
			if (executorOrTerminatedExecutorFlag != null) {
				boolean isAlive = ((Thread)executorOrTerminatedExecutorFlag).isAlive();
				if (!isAlive) {
					return (Boolean)(this.executorOrTerminatedExecutorFlag = !isAlive);
				}
				return !isAlive;
			}
			return false;
		}

		/**
		 * Tells whether the thread of a task that has been interrupted or stopped is no longer alive.
		 *
		 * @return {@code true} if the thread is no longer alive
		 * @throws TaskStateException if the task has not been submitted
		 */
		public boolean isTerminatedThreadNotAlive() {
			return isTerminatedThreadNotAlive(0);
		}

		/**
		 * Tells whether the thread of a task that has been interrupted or stopped is no longer alive, checking it again
		 * after a waiting time if it is still alive.
		 *
		 * @param waitingTime the time to wait before checking again, in milliseconds
		 * @return {@code true} if the thread is no longer alive
		 * @throws TaskStateException if the task has not been submitted
		 */
		public boolean isTerminatedThreadNotAlive(long waitingTime) {
			if (checkSubmitted() && isExecutorTerminated()) {
				return true;
			}
			if (waitingTime > 0) {
				Thread.waitFor(waitingTime);
			}
			return isExecutorTerminated();
		}

		/**
		 * Waits for the thread of a task that has been interrupted or stopped to be no longer alive, checking it at an
		 * interval.
		 *
		 * @param pingTime the interval between two checks, in milliseconds
		 * @return this task
		 */
		public T waitForTerminatedThreadNotAlive(long pingTime) {
			return waitForTerminatedThreadNotAlive(pingTime, 0);
		}

		/**
		 * Waits for the thread of a task that has been interrupted or stopped to be no longer alive, checking it at an
		 * interval for at most a number of times.
		 *
		 * @param pingTime the interval between two checks, in milliseconds
		 * @param tentative the maximum number of checks, or zero to check until the thread is no longer alive
		 * @return this task
		 */
		public T waitForTerminatedThreadNotAlive(long pingTime, long tentative) {
			if (tentative > 0) {
				while(!isTerminatedThreadNotAlive(pingTime) && (tentative-- > 0)) {}
			} else {
				while(!isTerminatedThreadNotAlive(pingTime)) {}
			}
			return (T)this;
		}

		/**
		 * Waits for the thread of a task that has been interrupted or stopped to be no longer alive, checking it at an
		 * interval and calling a consumer after each check that fails.
		 *
		 * @param <EXC> the type of the exception that the consumer can throw
		 * @param pingTime the interval between two checks, in milliseconds
		 * @param consumer the consumer, which receives the number of the attempt
		 * @return this task
		 */
		public <EXC extends Throwable> T waitForTerminatedThreadNotAlive(long pingTime, ThrowingConsumer<Integer, EXC> consumer) {
			return waitForTerminatedThreadNotAlive(pingTime, 0, consumer);
		}

		/**
		 * Waits for the thread of a task that has been interrupted or stopped to be no longer alive, checking it at an
		 * interval for at most a number of times and calling a consumer after each check that fails.
		 *
		 * @param <EXC> the type of the exception that the consumer can throw
		 * @param pingTime the interval between two checks, in milliseconds
		 * @param tentative the maximum number of checks, or zero to check until the thread is no longer alive
		 * @param consumer the consumer, which receives the number of the attempt
		 * @return this task
		 */
		public <EXC extends Throwable> T waitForTerminatedThreadNotAlive(long pingTime, long tentative, ThrowingConsumer<Integer, EXC> consumer) {
			int tentativeCount = 0;
			if (tentative > 0) {
				while(!isTerminatedThreadNotAlive(pingTime) && (tentative-- > 0)) {
					Executor.accept(consumer, ++tentativeCount);
				}
			} else {
				while(!isTerminatedThreadNotAlive(pingTime)) {
					Executor.accept(consumer, ++tentativeCount);
				}
			}
			return (T)this;
		}

		/**
		 * Tells whether the code of the task has been executed without exceptions.
		 *
		 * @return {@code true} if the code has been executed
		 */
		public boolean wasExecuted() {
			return executed;
		}

		/**
		 * Tells whether the task has started and its code has thrown an exception.
		 *
		 * @return {@code true} if the code has thrown an exception
		 */
		public boolean wasExecutedWithException() {
			return isStarted() && (exc != null);
		}

		/**
		 * Tells whether the task has been submitted.
		 *
		 * @return {@code true} if the task has been submitted
		 */
		public boolean isSubmitted() {
			return submitted;
		}

		/**
		 * Tells whether the monitoring of the tasks has marked the task as probably dead locked.
		 *
		 * @return {@code true} if the task is probably dead locked
		 */
		public boolean isProbablyDeadLocked() {
			return probablyDeadLocked;
		}

		synchronized void markAsProbablyDeadLocked() {
			probablyDeadLocked = true;
			executor.setName("PROBABLE DEAD-LOCKED THREAD -> " + executor.getName());
		}

		/**
		 * Waits for the task to start; it returns at once if it is called by the thread of the task.
		 *
		 * @return this task
		 * @throws TaskStateException if the task has not been submitted, is aborted or probably dead locked, or if the
		 * waiting is interrupted
		 */
		public T waitForStarting() {
			return waitForStarting(false, false, 0);
		}

		/**
		 * Waits for the task to start for at most a time; it returns at once if it is called by the thread of the task.
		 *
		 * @param timeout the maximum time to wait, in milliseconds, or zero to wait without a limit
		 * @return this task
		 * @throws TaskStateException if the task has not been submitted, is aborted or probably dead locked, or if the
		 * waiting is interrupted
		 */
		public T waitForStarting(long timeout) {
			return waitForStarting(false, false, timeout);
		}

		/**
		 * Waits for the task to start; it returns at once if it is called by the thread of the task.
		 *
		 * @param ignoreDeadLocked {@code true} to stop waiting if the task is probably dead locked, instead of throwing
		 * a {@link TaskStateException}
		 * @param ignoreSubmittedCheck {@code true} to wait also if the task has not been submitted
		 * @return this task
		 * @throws TaskStateException if the task has not been submitted and the check is not ignored, is aborted or
		 * probably dead locked, or if the waiting is interrupted
		 */
		public T waitForStarting(boolean ignoreDeadLocked, boolean ignoreSubmittedCheck) {
			return waitForStarting(ignoreDeadLocked, ignoreSubmittedCheck, 0);
		}

		/**
		 * Waits for the task to start for at most a time; it returns at once if it is called by the thread of the task.
		 *
		 * @param ignoreDeadLocked {@code true} to stop waiting if the task is probably dead locked, instead of throwing
		 * a {@link TaskStateException}
		 * @param ignoreSubmittedCheck {@code true} to wait also if the task has not been submitted
		 * @param timeout the maximum time to wait, in milliseconds, or zero to wait without a limit
		 * @return this task
		 * @throws TaskStateException if the task has not been submitted and the check is not ignored, is aborted or
		 * probably dead locked, or if the waiting is interrupted
		 */
		public T waitForStarting(boolean ignoreDeadLocked, boolean ignoreSubmittedCheck, long timeout) {
			if (timeout <= 0) {
				while(waitForStarting0(ignoreDeadLocked, ignoreSubmittedCheck, 0));
				return (T)this;
			}
			long timeAtStartWaiting = System.currentTimeMillis();
			while(waitForStarting0(ignoreDeadLocked, ignoreSubmittedCheck, timeout) &&
				((System.currentTimeMillis() - timeAtStartWaiting) < timeout)
			) {}
			return (T)this;
		}

		private boolean waitForStarting0(boolean ignoreDeadLocked, boolean ignoreSubmittedCheck, long timeout) {
			java.lang.Thread currentThread = java.lang.Thread.currentThread();
			if (currentThread == this.executor) {
				return false;
			}
			if (ignoreSubmittedCheck || checkSubmitted()) {
				if (!isStarted()) {
					synchronized (this) {
						if (!isStarted()) {
							try {
								if (probablyDeadLocked) {
									if (ignoreDeadLocked) {
										return false;
									}
									throw new TaskStateException(this, "could be dead locked");
								}
								if (isAborted()) {
									throw new TaskStateException(this, "is aborted");
								}
								wait(timeout);
								return true;
							} catch (InterruptedException exc) {
								throw new TaskStateException(this, "has been interrupted", exc);
							}
						}
					}
				}
			}
			return false;
		}

		private boolean checkSubmitted() {
			if (!isSubmitted()) {
				throw new TaskStateException(this, "is not submitted");
			}
			return true;
		}

		/**
		 * Waits for the task to finish; it returns at once if it is called by the thread of the task, and it returns
		 * with a warning in the log if the task is aborted.
		 *
		 * @return this task
		 * @throws TaskStateException if the task has not been submitted or is probably dead locked, or if the waiting
		 * is interrupted
		 */
		public T waitForFinish() {
			return waitForFinish(false, false, 0);
		}

		/**
		 * Waits for the task to finish for at most a time; it returns at once if it is called by the thread of the
		 * task, and it returns with a warning in the log if the task is aborted.
		 *
		 * @param timeout the maximum time to wait, in milliseconds, or zero to wait without a limit
		 * @return this task
		 * @throws TaskStateException if the task has not been submitted or is probably dead locked, or if the waiting
		 * is interrupted
		 */
		public T waitForFinish(long timeout) {
			return waitForFinish(false, false, timeout);
		}

		/**
		 * Waits for the task to finish; it returns at once if it is called by the thread of the task, and it returns
		 * with a warning in the log if the task is aborted.
		 *
		 * @param ignoreDeadLocked {@code true} to stop waiting if the task is probably dead locked, instead of throwing
		 * a {@link TaskStateException}
		 * @param ignoreSubmittedCheck {@code true} to wait also if the task has not been submitted
		 * @return this task
		 * @throws TaskStateException if the task has not been submitted and the check is not ignored, is probably dead
		 * locked, or if the waiting is interrupted
		 */
		public T waitForFinish(boolean ignoreDeadLocked, boolean ignoreSubmittedCheck) {
			return waitForFinish(ignoreDeadLocked, ignoreSubmittedCheck, 0);
		}

		/**
		 * Waits for the task to finish for at most a time; it returns at once if it is called by the thread of the
		 * task, and it returns with a warning in the log if the task is aborted.
		 *
		 * @param ignoreDeadLocked {@code true} to stop waiting if the task is probably dead locked, instead of throwing
		 * a {@link TaskStateException}
		 * @param ignoreSubmittedCheck {@code true} to wait also if the task has not been submitted
		 * @param timeout the maximum time to wait, in milliseconds, or zero to wait without a limit
		 * @return this task
		 * @throws TaskStateException if the task has not been submitted and the check is not ignored, is probably dead
		 * locked, or if the waiting is interrupted
		 */
		public T waitForFinish(boolean ignoreDeadLocked, boolean ignoreSubmittedCheck, long timeout) {
			if (timeout <= 0) {
				while(waitForFinish0(ignoreDeadLocked, ignoreSubmittedCheck, 0));
				return (T)this;
			}
			long timeAtStartWaiting = System.currentTimeMillis();
			while(waitForFinish0(ignoreDeadLocked, ignoreSubmittedCheck, timeout) &&
				((System.currentTimeMillis() - timeAtStartWaiting) < timeout)
			) {}
			return (T)this;
		}

		private boolean waitForFinish0(boolean ignoreDeadLocked, boolean ignoreSubmittedCheck, long timeout) {
			java.lang.Thread currentThread = java.lang.Thread.currentThread();
			if (currentThread == this.executor) {
				return false;
			}
			if (ignoreSubmittedCheck || checkSubmitted()) {
				if (!hasFinished()) {
					synchronized (this) {
						if (!hasFinished()) {
							try {
								if (probablyDeadLocked) {
									if (ignoreDeadLocked) {
										return false;
									}
									throw new TaskStateException(this, "could be dead locked");
								}
								if (isAborted()) {
									ManagedLoggerRepository.logWarn(getClass()::getName, "Task is aborted:{} ", getInfoAsString());
									return false;
								}
								wait(timeout);
								return true;
							} catch (InterruptedException exc) {
								throw new TaskStateException(this, "has been interrupted", exc);
							}
						}
					}
				}
			}
			return false;
		}

		void execute() {
			try {
				try {
					synchronized (this) {
						if (aborted) {
							notifyAll();
							clear();
							return;
						}
					}
					startTime = System.currentTimeMillis();
					getQueuedTasksExecutor().tasksInExecution.put(this, this);
					synchronized (this) {
						notifyAll();
					}
				} catch (Throwable exc) {
					this.exc = exc;
					startTime = null;
					if ((exceptionHandler == null) || !(exceptionHandled = exceptionHandler.test((T)this, exc))) {
						throw exc;
					}
					forceAbort();
					return;
				}
				try {
					execute0();
					executed = true;
					++getQueuedTasksExecutor().executedTasksCount;
				} catch (Throwable exc) {
					this.exc = exc;
					if ((exceptionHandler == null) || !(exceptionHandled = exceptionHandler.test((T)this, exc))) {
						throw exc;
					}
				}
			} catch (Throwable exc) {
				logException(exc);
				forceAbort();
				return;
			} finally {
				markAsFinished();
			}
		}

		private synchronized void forceAbort() {
			aborted = true;
			notifyAll();
			clear();
		}

		/**
		 * Returns the information about the task: its priority and state, the stack trace of its thread and where it
		 * was created, if recorded.
		 *
		 * @return the information about the task
		 */
		public String getInfoAsString() {
			if (this.getCreatorInfos() != null) {
				Thread executor = this.executor;
				return Strings.compile("\n\tTask hash code: {}\n\tTask status: {} {} \n\tcreated at: {}",
					this.hashCode(),
					Strings.compile("\n\t\tpriority: {}\n\t\tstarted: {}\n\t\taborted: {}\n\t\tfinished: {}", priority, isStarted(), isAborted(), hasFinished()),
					executor != null ? "\n\t" + executor + Strings.from(executor.getStackTrace(),2) : "",
					Strings.from(this.getCreatorInfos(), 2)
				);
			}
			return Strings.compile("\n\tTask hash code: {}\n\tTask status: {} {}",
				this.hashCode(),
				Strings.compile("\n\t\tpriority: {}\n\t\tstarted: {}\n\t\taborted: {}\n\t\tfinished: {}", priority, isStarted(), isAborted(), hasFinished()),
				executor != null ? "\n\t" + executor + Strings.from(executor.getStackTrace(),2) : ""
			);
		}

		/**
		 * Logs the information about the task.
		 */
		public void logInfo() {
			ManagedLoggerRepository.logInfo(getClass()::getName, getInfoAsString());
		}

		/**
		 * Logs the exception thrown by the code of the task, with where the task was created, if recorded.
		 */
		public void logException() {
			logException(exc);
		}

		private void logException(Throwable exc) {
			java.lang.Thread executor = this.executor;
			if (executor != null) {
				ManagedLoggerRepository.logError(getClass()::getName, Strings.compile(
					"Exception occurred while executing {} ({}): \n\t\t{}: {}{}",
					this,
					this.executor,
					exc.toString(),
					Strings.from(exc.getStackTrace(), 2),
					this.getCreatorInfos() != null ?
						"\n\tthat was created at:" + Strings.from(this.getCreatorInfos(), 2)
						: ""
				));
				return;
			}
			ManagedLoggerRepository.logError(getClass()::getName, Strings.compile(
				"Exception occurred while executing {}: \n\t\t{}: {}{}",
				this,
				exc.toString(),
				Strings.from(exc.getStackTrace(), 2),
				this.getCreatorInfos() != null ?
					"\n\tthat was created at:" + Strings.from(this.getCreatorInfos(), 2)
					: ""
			));
		}

		void clear() {
			getQueuedTasksExecutor().tasksInExecution.remove(this);
			if (runOnlyOnce) {
				runOnlyOnceTasks.remove(id);
			}
			executable = null;
			java.lang.Thread creator = this.creator;
			if (creator != null) {
				Synchronizer.execute(Objects.getId(creator), () -> {
					Collection<TaskAbst<?, ?>> creatorChildTasks = taskCreatorThreadsForChildTasks.get(creator);
					if (creatorChildTasks != null) {
						creatorChildTasks.remove(this);
						if (creatorChildTasks.isEmpty()) {
							taskCreatorThreadsForChildTasks.remove(creator);
						}
					}
				});
			}
			this.creator = null;
			executor = null;
			this.queuedTasksExecutor = null;
		}

		void markAsFinished() {
			try {
				finished = true;
			} finally {
				synchronized(this) {
					notifyAll();
				}
				clear();
			}
		}

		abstract void execute0() throws Throwable;

		T setExecutor(Thread thread) {
			executor = thread.setExecutable(thr -> this.execute());
			executor.setPriority(this.priority);
			QueuedTaskExecutor queuedTasksExecutor = getQueuedTasksExecutor();
			if (name != null) {
				executor.setName(queuedTasksExecutor.name + " - " + name);
			} else {
				executor.setIndexedName(queuedTasksExecutor.name + " " + executor.typeName.toLowerCase() + " executor");
			}
			return (T)this;
		}

		/**
		 * Changes the priority of the task, which is also given to its thread if it has one; a task created by a
		 * {@link Group} is moved, if it is still in the queue, to the executor of the new priority.
		 *
		 * @param priority the new priority
		 * @return {@code true} if the new priority has been given to the thread of the task, or if the task has been
		 * moved to another executor
		 */
		public boolean changePriority(int priority) {
			this.priority = priority;
			if (executor != null) {
				executor.setPriority(this.priority);
				return true;
			}
			return false;
		}

		/**
		 * Gives the task the priority of the current thread, as {@link #changePriority(int)} does.
		 *
		 * @return {@code true} if the new priority has been given to the thread of the task, or if the task has been
		 * moved to another executor
		 */
		public boolean setPriorityToCurrentThreadPriority() {
			return changePriority(java.lang.Thread.currentThread().getPriority());
		}

		/**
		 * Returns the priority of the task.
		 *
		 * @return the priority of the task
		 */
		public int getPriority() {
			return priority;
		}

		/**
		 * Returns the exception thrown by the code of the task.
		 *
		 * @return the exception, or {@code null} if the code has not thrown one
		 */
		public Throwable getException() {
			return exc;
		}

		/**
		 * Submits the task, which is added to the queue of its executor unless it must run only once and cannot be
		 * executed, as described in {@link #runOnlyOnce(String, Supplier)}.
		 *
		 * @return this task, or the task with the same id that runs in its place
		 * @throws TaskStateException if the task is aborted or has already been submitted
		 */
		public final T submit() {
			if (isAborted()) {
				throw new TaskStateException(this, "is aborted");
			}
			if (!submitted) {
				synchronized(this) {
					if (!submitted) {
						submitted = true;
					} else {
						throw new TaskStateException(this, "is already submitted");
					}
				}
			} else {
				throw new TaskStateException(this, "is already submitted");
			}
			return addToQueue();
		}

		T addToQueue() {
			return getQueuedTasksExecutor().addToQueue((T)this, false);
		}

		/**
		 * Aborts the task if it has not started yet, otherwise waits for it to finish.
		 *
		 * @return this task
		 */
		public T abortOrWaitForFinish() {
			return abortOrWaitForFinish(false, false);
		}

		/**
		 * Aborts the task if it has not started yet, otherwise waits for it to finish.
		 *
		 * @param ignoreDeadLocked {@code true} to stop waiting if the task is probably dead locked, instead of throwing
		 * a {@link TaskStateException}
		 * @param ignoreSubmittedCheck {@code true} to wait also if the task has not been submitted
		 * @return this task
		 */
		public T abortOrWaitForFinish(boolean ignoreDeadLocked, boolean ignoreSubmittedCheck) {
			if (!abort().isAborted()) {
				waitForFinish(ignoreDeadLocked, ignoreSubmittedCheck);
			}
			return (T)this;
		}

		/**
		 * Aborts the task if it has not started yet, as {@link QueuedTaskExecutor#abort(TaskAbst)} does.
		 *
		 * @return this task
		 */
		public T abort() {
			getQueuedTasksExecutor().abort((T)this);
			return (T)this;
		}

		/**
		 * Aborts the task if it has not started yet, otherwise stops its thread and the tasks created by that thread,
		 * as {@link QueuedTaskExecutor#kill(TaskAbst)} does.
		 *
		 * @return this task
		 * @deprecated stopping a thread is inherently unsafe, and from Java 20 the thread is only interrupted: use
		 * {@link #interrupt()}
		 */
		@Deprecated/*(since="12.60.0")*/
		public T kill() {
			return kill(true);
		}

		/**
		 * Aborts the task if it has not started yet, otherwise interrupts its thread and the tasks created by that
		 * thread, as {@link QueuedTaskExecutor#interrupt(TaskAbst)} does.
		 *
		 * @return this task
		 */
		public T interrupt() {
			return interrupt(true);
		}

		/**
		 * Aborts the task if it has not started yet, otherwise stops its thread and, if requested, the tasks created by
		 * that thread, as {@link QueuedTaskExecutor#kill(TaskAbst, boolean)} does.
		 *
		 * @param terminateChildren {@code true} to stop also the tasks created by the thread of the task
		 * @return this task
		 * @deprecated stopping a thread is inherently unsafe, and from Java 20 the thread is only interrupted: use
		 * {@link #interrupt(boolean)}
		 */
		@Deprecated/*(since="12.60.0")*/
		public T kill(boolean terminateChildren) {
			getQueuedTasksExecutor().kill((T)this, terminateChildren);
			return (T)this;
		}

		/**
		 * Aborts the task if it has not started yet, otherwise interrupts its thread and, if requested, the tasks
		 * created by that thread, as {@link QueuedTaskExecutor#interrupt(TaskAbst, boolean)} does.
		 *
		 * @param terminateChildren {@code true} to interrupt also the tasks created by the thread of the task
		 * @return this task
		 */
		public T interrupt(boolean terminateChildren) {
			getQueuedTasksExecutor().interrupt((T)this, terminateChildren);
			return (T)this;
		}

		abstract QueuedTaskExecutor getQueuedTasksExecutor();

		abstract QueuedTaskExecutor retrieveQueuedTasksExecutorOf(java.lang.Thread thread);
	}

	/**
	 * A task that executes code without producing a value.
	 */
	public static abstract class Task extends TaskAbst<ThrowingConsumer<QueuedTaskExecutor.Task, ? extends Throwable>, Task> {

		Task(ThrowingConsumer<Task, ? extends Throwable> executable, boolean creationTracking) {
			super(executable, creationTracking);
		}

		@Override
		void execute0() throws Throwable {
			this.executable.accept(this);
		}

		/**
		 * Waits for the task to finish and throws the exception thrown by its code, if it has not been handled, even
		 * though it is not declared.
		 *
		 * @throws TaskStateException if the task has not completed its execution, for example because its code has
		 * thrown an exception that has been handled
		 */
		public void join() {
			join(false, false, 0);
		}

		/**
		 * Waits for the task to finish for at most a time and throws the exception thrown by its code, if it has not
		 * been handled, even though it is not declared.
		 *
		 * @param timeout the maximum time to wait, in milliseconds, or zero to wait without a limit
		 * @throws TaskStateException if the task has not completed its execution
		 */
		public void join(long timeout) {
			join(false, false, timeout);
		}

		/**
		 * Waits for the task to finish for at most a time and throws the exception thrown by its code, if it has not
		 * been handled, even though it is not declared.
		 *
		 * @param ignoreDeadLocked {@code true} to stop waiting if the task is probably dead locked
		 * @param ignoreSubmittedCheck {@code true} to wait also if the task has not been submitted
		 * @param timeout the maximum time to wait, in milliseconds, or zero to wait without a limit
		 * @throws TaskStateException if the task has not completed its execution
		 */
		public void join(boolean ignoreDeadLocked, boolean ignoreSubmittedCheck, long timeout) {
			waitForFinish(ignoreDeadLocked, ignoreSubmittedCheck, timeout);
			Throwable exception = getException();
			if ((exception != null) && !exceptionHandled) {
				org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exception);
			}
			if (!wasExecuted()) {
				throw new TaskStateException(this, "is not completed");
			}
		}

	}

	/**
	 * A task that executes code that produces a value.
	 *
	 * @param <T> the type of the value
	 */
	public static abstract class ProducerTask<T> extends TaskAbst<ThrowingFunction<QueuedTaskExecutor.ProducerTask<T>, T, ? extends Throwable>, ProducerTask<T>> {
		private T result;

		ProducerTask(ThrowingFunction<QueuedTaskExecutor.ProducerTask<T>, T, ? extends Throwable> executable, boolean creationTracking) {
			super(executable, creationTracking);
		}

		@Override
		void execute0() throws Throwable {
			result = executable.apply(this);
		}

		/**
		 * Waits for the task to finish and returns the value produced; it throws the exception thrown by the code, if
		 * it has not been handled, even though it is not declared.
		 *
		 * @return the value produced
		 * @throws TaskStateException if the task has not completed its execution, for example because its code has
		 * thrown an exception that has been handled
		 */
		public T join() {
			return join(false, false, 0);
		}

		/**
		 * Waits for the task to finish for at most a time and returns the value produced; it throws the exception
		 * thrown by the code, if it has not been handled, even though it is not declared.
		 *
		 * @param timeout the maximum time to wait, in milliseconds, or zero to wait without a limit
		 * @return the value produced
		 * @throws TaskStateException if the task has not completed its execution
		 */
		public T join(long timeout) {
			return join(false, false, timeout);
		}

		/**
		 * Waits for the task to finish for at most a time and returns the value produced; it throws the exception
		 * thrown by the code, if it has not been handled, even though it is not declared.
		 *
		 * @param ignoreDeadLocked {@code true} to stop waiting if the task is probably dead locked
		 * @param ignoreSubmittedCheck {@code true} to wait also if the task has not been submitted
		 * @param timeout the maximum time to wait, in milliseconds, or zero to wait without a limit
		 * @return the value produced
		 * @throws TaskStateException if the task has not completed its execution
		 */
		public T join(boolean ignoreDeadLocked, boolean ignoreSubmittedCheck, long timeout) {
			waitForFinish(ignoreDeadLocked, ignoreSubmittedCheck, timeout);
			Throwable exception = getException();
			if ((exception != null) && !exceptionHandled) {
				return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exception);
			}
			if (!wasExecuted()) {
				throw new TaskStateException(this, "is not completed");
			}
			return result;
		}

		/**
		 * Returns the value produced, without waiting for the task.
		 *
		 * @return the value produced, or {@code null} if the task has not produced it yet
		 */
		public T get() {
			return result;
		}

	}

	/**
	 * A group of executors, one for each configured priority: each task is executed by the executor of its priority or,
	 * if that priority is not configured, of the nearest higher priority, or of the highest one. The executors are
	 * created when the first task is created.
	 * <p>
	 * The background executor of the library, supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#BackgroundExecutor}, is a group configured through
	 * the {@code background-executor.*} properties.
	 */
	public static class Group implements Identifiable {
		String name;
		Map<Integer, QueuedTaskExecutor> queuedTasksExecutors;
		TasksMonitorer allTasksMonitorer;
		Consumer<Group> initializator;
		Integer[] definedPriorites;

		Group(Map<String, Object> configuration) {
			//Implemented deferred initialization (since 10.0.0, the previous version is 9.5.2)
			initializator = queuedTasksExecutorGroup -> {
				String name = IterableObjectHelper.resolveStringValue(
					ResolveConfig.forNamedKey("name")
					.on(configuration)
				);
				Thread.Supplier mainThreadSupplier = (Thread.Supplier)configuration.get("thread-supplier");
				Boolean isDaemon = Objects.toBoolean(
					IterableObjectHelper.resolveValue(
						ResolveConfig.forNamedKey("daemon")
						.on(configuration)
					)
				);
				queuedTasksExecutorGroup.name = name;
				Map<Integer, QueuedTaskExecutor> queuedTasksExecutors = new HashMap<>();
				for (int i = 0;  i < java.lang.Thread.MAX_PRIORITY; i++) {
					Object priorityAsObject = IterableObjectHelper.resolveValue(
						ResolveConfig.forNamedKey("queued-task-executor[" + i + "].priority")
						.on(configuration)
					);
					if (priorityAsObject != null) {
						int priority = Objects.toInt(priorityAsObject);
						if ((priority < java.lang.Thread.MIN_PRIORITY) || (priority > java.lang.Thread.MAX_PRIORITY)) {
							throw new IllegalArgumentException(
								Strings.compile(
									"Value of '{}' is not correct: it must be between {} and {}",
									"queued-task-executor[" + i + "].priority",
									java.lang.Thread.MIN_PRIORITY, java.lang.Thread.MAX_PRIORITY
								)
							);
						}
						String queuedTasksExecutorName =
							IterableObjectHelper.resolveStringValue(
								ResolveConfig.forNamedKey("queued-task-executor[" + i + "].name")
								.on(configuration)
							);
						Thread.Supplier queuedTasksExecutorThreadSupplier =
							IterableObjectHelper.resolveValue(
								ResolveConfig.forNamedKey("queued-task-executor[" + i + "].thread-supplier")
								.on(configuration)
						);
						if (queuedTasksExecutorThreadSupplier == null) {
							queuedTasksExecutorThreadSupplier = mainThreadSupplier;
						}
						Object isQueuedTasksExecutorDaemonAsObject =
							IterableObjectHelper.resolveValue(
								ResolveConfig.forNamedKey("queued-task-executor[" + i + "].daemon")
								.on(configuration)
							);
						Boolean isQueuedTasksExecutorDaemon = isDaemon;
						if (isQueuedTasksExecutorDaemonAsObject != null) {
							isQueuedTasksExecutorDaemon = Objects.toBoolean(
								isQueuedTasksExecutorDaemonAsObject
							);
						}
						queuedTasksExecutors.put(
							priority,
							createQueuedTasksExecutor(
								name + " - " + queuedTasksExecutorName,
								queuedTasksExecutorThreadSupplier,
								priority,
								isQueuedTasksExecutorDaemon
							)
						);
					}
				}
				definedPriorites = queuedTasksExecutors.keySet().toArray(
					definedPriorites = new Integer[queuedTasksExecutors.size()]
				);
				this.queuedTasksExecutors = queuedTasksExecutors;
			};
		}

		/**
		 * Enables or disables, in all the executors, the recording of where the tasks created afterwards are created.
		 *
		 * @param flag {@code true} to record where the tasks are created
		 * @return this group
		 */
		public Group setTasksCreationTrackingFlag(boolean flag) {
			if (initializator == null) {
				setTasksCreationTrackingFlag(this, flag);
			} else {
				initializator = initializator.andThen(queuedTasksExecutorGroup -> {
					setTasksCreationTrackingFlag(queuedTasksExecutorGroup, flag);
				});
			}
			return this;
		}

		private void setTasksCreationTrackingFlag(Group queuedTasksExecutorGroup, boolean flag) {
			for (Entry<Integer, QueuedTaskExecutor> queuedTasksExecutorBox : queuedTasksExecutorGroup.queuedTasksExecutors.entrySet()) {
				queuedTasksExecutorBox.getValue().setTasksCreationTrackingFlag(flag);
			}
		}

		/**
		 * Starts the monitoring of all the tasks of the group with a configuration, which replaces the current
		 * monitoring.
		 *
		 * @param config the configuration of the monitoring
		 * @return this group
		 */
		public Group startAllTasksMonitoring(TasksMonitorer.Config config) {
			if (initializator == null) {
				startAllTasksMonitoring(this, config);
			} else {
				Synchronizer.execute(getOperationId("initialization"), () -> {
					if (initializator != null) {
						initializator = initializator.andThen(queuedTasksExecutorGroup -> {
							startAllTasksMonitoring(this, config);
						});
					} else {
						startAllTasksMonitoring(this, config);
					}
				});
			}
			return this;
		}

		synchronized void startAllTasksMonitoring(Group queuedTasksExecutorGroup, TasksMonitorer.Config config) {
			TasksMonitorer allTasksMonitorer = queuedTasksExecutorGroup.allTasksMonitorer;
			if (allTasksMonitorer != null) {
				allTasksMonitorer.close();
			}
			queuedTasksExecutorGroup.allTasksMonitorer = new TasksMonitorer(queuedTasksExecutorGroup, config).start();
		}

		/**
		 * Creates a group from the configuration properties whose keys start with a prefix followed by a dot:
		 * {@code name}, {@code daemon} and {@code thread-supplier} for the group, {@code undestroyable-from-external}
		 * to allow the shutdown only from the class that created the group, and, for each executor at the index
		 * {@code i}, the properties {@code queued-task-executor[i].name}, {@code queued-task-executor[i].priority},
		 * which must be between 1 and 10, {@code queued-task-executor[i].daemon} and
		 * {@code queued-task-executor[i].thread-supplier}.
		 *
		 * @param keyPrefix the prefix of the keys, such as {@code background-executor}
		 * @param configuration the configuration properties
		 * @return the new group
		 * @throws IllegalArgumentException if the priority of an executor is not between 1 and 10
		 */
		public static Group create(
			String keyPrefix,
			Map<String, Object> configuration
		) {
			configuration = IterableObjectHelper.resolveValues(
				ResolveConfig.forAllKeysThat((Predicate<String>)(key) ->
					key.startsWith(keyPrefix + "."))
				.on(configuration)
			);
			Map<String, Object> finalConfiguration = new HashMap<>();
			boolean undestroyableFromExternal = Objects.toBoolean(
				IterableObjectHelper.resolveValue(
					ResolveConfig.forNamedKey(keyPrefix + ".undestroyable-from-external")
					.on(configuration)
				)
			);
			for (Entry<String, Object> entry : configuration.entrySet()) {
				Object value = entry.getValue();
				if ((value instanceof Collection) && (((Collection<Object>)value).size() == 1)) {
					value = ((Collection<Object>)value).iterator().next();
				}
				finalConfiguration.put(entry.getKey().replace(keyPrefix +".", ""), value);
			}
			if (!undestroyableFromExternal) {
				return new Group(
					finalConfiguration
				);
			} else {
				return new Group(
					finalConfiguration
				) {
					StackTraceElement[] stackTraceOnCreation = Thread.currentThread().getStackTrace();

					@Override
					public boolean shutDown(boolean waitForTasksTermination) {
						if (Methods.retrieveExternalCallerInfo().getClassName().equals(Methods.retrieveExternalCallerInfo(stackTraceOnCreation).getClassName())) {
							return super.shutDown(waitForTasksTermination);
						}
						return false;
					}
				};
			}
		}

		/**
		 * Creates a task that produces a value, with the priority of the current thread.
		 *
		 * @param <T> the type of the value
		 * @param executable the code that produces the value, which receives the task
		 * @return the new task
		 */
		public <T> ProducerTask<T> createProducerTask(ThrowingFunction<ProducerTask<T>, T, ? extends Throwable> executable) {
			return createProducerTask(executable, java.lang.Thread.currentThread().getPriority());
		}

		/**
		 * Creates a task that produces a value, with a priority.
		 *
		 * @param <T> the type of the value
		 * @param executable the code that produces the value, which receives the task
		 * @param priority the priority of the task
		 * @return the new task
		 */
		public <T> ProducerTask<T> createProducerTask(ThrowingFunction<ProducerTask<T>, T, ? extends Throwable> executable, int priority) {
			return getByPriority(priority).createProducerTask(executable);
		}

		/**
		 * Creates a task that produces a value, with the priority of the current thread.
		 *
		 * @param <T> the type of the value
		 * @param executable the code that produces the value
		 * @return the new task
		 */
		public <T> ProducerTask<T> createProducerTask(ThrowingSupplier<T, ? extends Throwable> executable) {
			return createProducerTask(executable, java.lang.Thread.currentThread().getPriority());
		}

		/**
		 * Creates a task that produces a value, with a priority.
		 *
		 * @param <T> the type of the value
		 * @param executable the code that produces the value
		 * @param priority the priority of the task
		 * @return the new task
		 */
		public <T> ProducerTask<T> createProducerTask(ThrowingSupplier<T, ? extends Throwable> executable, int priority) {
			return getByPriority(priority).createProducerTask(executable);
		}

		QueuedTaskExecutor getByPriority(int priority) {
			QueuedTaskExecutor queuedTasksExecutor = null;
			//Implemented deferred initialization (since 10.0.0, the previous version is 9.5.2)
			try {
				queuedTasksExecutor = queuedTasksExecutors.get(priority);
			} catch (NullPointerException exc) {
				if (queuedTasksExecutors == null) {
					if (initializator != null) {
						Synchronizer.execute(getOperationId("initialization"), () -> {
							if (initializator != null) {
								initializator.accept(this);
								initializator = null;
							}
						});
					}
				}
				queuedTasksExecutor = queuedTasksExecutors.get(priority);
			}
			if (queuedTasksExecutor == null) {
				queuedTasksExecutor = queuedTasksExecutors.get(checkAndCorrectPriority(priority));
			}
			return queuedTasksExecutor;
		}

		int checkAndCorrectPriority(int priority) {
			if (queuedTasksExecutors.get(priority) != null) {
				return priority;
			}
			if ((priority < java.lang.Thread.MIN_PRIORITY) || (priority > java.lang.Thread.MAX_PRIORITY)) {
				throw new IllegalArgumentException(
					Strings.compile(
						"Priority value must be between {} and {}",
						java.lang.Thread.MIN_PRIORITY, java.lang.Thread.MAX_PRIORITY
					)
				);
			}
			Integer currentMaxPriorityHandled = definedPriorites[definedPriorites.length -1];
			if (priority > currentMaxPriorityHandled) {
				return currentMaxPriorityHandled;
			}
			for (Integer definedPriorite : definedPriorites) {
				if (priority < definedPriorite) {
					return definedPriorite;
				}
			}
			return definedPriorites[definedPriorites.length -1];
		}

		/**
		 * Creates a task with the priority of the current thread.
		 *
		 * @param executable the code to execute, which receives the task
		 * @return the new task
		 */
		public Task createTask(ThrowingConsumer<QueuedTaskExecutor.Task, ? extends Throwable> executable) {
			return createTask(executable, java.lang.Thread.currentThread().getPriority());
		}

		/**
		 * Creates a task with a priority.
		 *
		 * @param executable the code to execute, which receives the task
		 * @param priority the priority of the task
		 * @return the new task
		 */
		public Task createTask(ThrowingConsumer<QueuedTaskExecutor.Task, ? extends Throwable> executable, int priority) {
			return getByPriority(priority).createTask(executable);
		}

		/**
		 * Creates a task with the priority of the current thread.
		 *
		 * @param executable the code to execute
		 * @return the new task
		 */
		public Task createTask(ThrowingRunnable<? extends Throwable> executable) {
			return createTask(executable, java.lang.Thread.currentThread().getPriority());
		}

		/**
		 * Creates a task with a priority.
		 *
		 * @param executable the code to execute
		 * @param priority the priority of the task
		 * @return the new task
		 */
		public Task createTask(ThrowingRunnable<? extends Throwable> executable, int priority) {
			return getByPriority(priority).createTask(executable);
		}

		QueuedTaskExecutor createQueuedTasksExecutor(String executorName, Thread.Supplier threadSupplier, int priority, boolean isDaemon) {
			return new QueuedTaskExecutor(executorName, threadSupplier, priority, isDaemon) {

				@Override
				<T> Function<ThrowingFunction<QueuedTaskExecutor.ProducerTask<T>, T, ? extends Throwable>, QueuedTaskExecutor.ProducerTask<T>> getProducerTaskSupplier() {
					return executable -> new QueuedTaskExecutor.ProducerTask<T>(executable, taskCreationTrackingEnabled) {

						@Override
						QueuedTaskExecutor getQueuedTasksExecutor() {
							return this.queuedTasksExecutor != null?
								this.queuedTasksExecutor : Group.this.getByPriority(this.priority);
						}

						@Override
						public boolean changePriority(int priority) {
							return Group.this.changePriority(this, priority);
						}

						@Override
						QueuedTaskExecutor retrieveQueuedTasksExecutorOf(java.lang.Thread thread) {
							return Group.this.getByPriority(thread.getPriority());
						}

					};
				}

				@Override
				<T> Function<ThrowingConsumer<QueuedTaskExecutor.Task, ? extends Throwable> , QueuedTaskExecutor.Task> getTaskSupplier() {
					return executable -> new QueuedTaskExecutor.Task(executable, taskCreationTrackingEnabled) {

						@Override
						QueuedTaskExecutor getQueuedTasksExecutor() {
							return this.queuedTasksExecutor != null?
								this.queuedTasksExecutor : Group.this.getByPriority(this.priority);
						}

						@Override
						public boolean changePriority(int priority) {
							return Group.this.changePriority(this, priority);
						}

						@Override
						QueuedTaskExecutor retrieveQueuedTasksExecutorOf(java.lang.Thread thread) {
							return Group.this.getByPriority(thread.getPriority());
						}
					};
				}

				@Override
				public QueuedTaskExecutor waitForTasksEnding(int priority, boolean ignoreDeadLocked) {
					if (priority == defaultPriority) {
						if (!tasksQueue.isEmpty()) {
							synchronized(executingFinishedWaiterMutex) {
								if (!tasksQueue.isEmpty()) {
									try {
										executingFinishedWaiterMutex.wait();
									} catch (InterruptedException exc) {
										ManagedLoggerRepository.logError(getClass()::getName, exc);
									}
								}
							}
						}
						tasksInExecution.keySet().stream().forEach(task -> {
							//logInfo("{}", queueConsumer);
							//task.logInfo();
							task.waitForFinish(ignoreDeadLocked, false);
						});
					} else {
						tasksQueue.stream().forEach(executable ->
							executable.changePriority(priority)
						);
						waitForTasksInExecutionEnding(priority, ignoreDeadLocked);
					}
					return this;
				}

				@Override
				public <E, T extends TaskAbst<E, T>> QueuedTaskExecutor waitFor(T task, int priority, boolean ignoreDeadLocked) {
					task.waitForFinish(ignoreDeadLocked, false);
					return this;
				}

			};
		}

		<E, T extends TaskAbst<E, T>> boolean changePriority(T task, int priority) {
			int oldPriority = task.priority;
			int newPriority = checkAndCorrectPriority(priority);
			if (oldPriority != priority) {
				synchronized (task) {
					if (getByPriority(oldPriority).tasksQueue.remove(task)) {
						task.priority = newPriority;
						QueuedTaskExecutor queuedTasksExecutor = getByPriority(newPriority);
						task.queuedTasksExecutor = null;
						task.executor = null;
						queuedTasksExecutor.addToQueue(task, true);
						return true;
					}
				}
			}
			return false;
		}

		/**
		 * Tells whether the group has been shut down.
		 *
		 * @return {@code true} if the group has been shut down
		 */
		public boolean isClosed() {
			return queuedTasksExecutors == null;
		}

		/**
		 * Waits for the tasks of all the executors to finish, ending with the executor of the priority of the current
		 * thread.
		 *
		 * @return this group
		 */
		public Group waitForTasksEnding() {
			return waitForTasksEnding(java.lang.Thread.currentThread().getPriority(), false, false);
		}

		/**
		 * Waits for the tasks of all the executors to finish, ending with the executor of the priority of the current
		 * thread.
		 *
		 * @param ignoreDeadLocked {@code true} to stop waiting for a task that is probably dead locked, instead of
		 * throwing a {@link TaskStateException}
		 * @return this group
		 */
		public Group waitForTasksEnding(boolean ignoreDeadLocked) {
			return waitForTasksEnding(java.lang.Thread.currentThread().getPriority(), false, ignoreDeadLocked);
		}

		/**
		 * Waits for the tasks of all the executors to finish, ending with the executor of the priority of the current
		 * thread: if requested, it waits again as long as new tasks are added.
		 *
		 * @param waitForNewAddedTasks {@code true} to wait also for the tasks added during the waiting
		 * @param ignoreDeadLocked {@code true} to stop waiting for a task that is probably dead locked, instead of
		 * throwing a {@link TaskStateException}
		 * @return this group
		 */
		public Group waitForTasksEnding(boolean waitForNewAddedTasks, boolean ignoreDeadLocked) {
			return waitForTasksEnding(java.lang.Thread.currentThread().getPriority(), waitForNewAddedTasks, ignoreDeadLocked);
		}

		/**
		 * Waits for the tasks of all the executors to finish, ending with the executor of a priority, whose priority is
		 * given to the threads waited for: if requested, it waits again as long as new tasks are added. If no task has
		 * been created yet, it returns at once.
		 *
		 * @param priority the priority
		 * @param waitForNewAddedTasks {@code true} to wait also for the tasks added during the waiting
		 * @param ignoreDeadLocked {@code true} to stop waiting for a task that is probably dead locked, instead of
		 * throwing a {@link TaskStateException}
		 * @return this group
		 */
		public Group waitForTasksEnding(int priority, boolean waitForNewAddedTasks, boolean ignoreDeadLocked) {
			//Implemented deferred initialization (since 10.0.0, the previous version is 9.5.2)
			Synchronizer.execute(getOperationId("initialization"), () -> {
				if (initializator != null) {
					return;
				}
				QueuedTaskExecutor lastToBeWaitedFor = getByPriority(priority);
				for (Entry<Integer, QueuedTaskExecutor> queuedTasksExecutorBox : queuedTasksExecutors.entrySet()) {
					QueuedTaskExecutor queuedTasksExecutor = queuedTasksExecutorBox.getValue();
					if (queuedTasksExecutor != lastToBeWaitedFor) {
						queuedTasksExecutor.waitForTasksEnding(priority, waitForNewAddedTasks, ignoreDeadLocked);
					}
				}
				lastToBeWaitedFor.waitForTasksEnding(priority, waitForNewAddedTasks, ignoreDeadLocked);
				for (Entry<Integer, QueuedTaskExecutor> queuedTasksExecutorBox : queuedTasksExecutors.entrySet()) {
					QueuedTaskExecutor queuedTasksExecutor = queuedTasksExecutorBox.getValue();
					if (waitForNewAddedTasks && (!queuedTasksExecutor.tasksQueue.isEmpty() || !queuedTasksExecutor.tasksInExecution.isEmpty())) {
						waitForTasksEnding(priority, waitForNewAddedTasks, ignoreDeadLocked);
						break;
					}
				}
			});
			return this;
		}

		/**
		 * Waits for a task to finish, after giving it the priority of the current thread.
		 *
		 * @param <E> the type of the code executed by the task
		 * @param <T> the type of the task
		 * @param task the task
		 * @param ignoreDeadLocked {@code true} to stop waiting if the task is probably dead locked, instead of throwing
		 * a {@link TaskStateException}
		 * @return this group
		 */
		public <E, T extends TaskAbst<E, T>> Group waitFor(T task, boolean ignoreDeadLocked) {
			return waitFor(task, java.lang.Thread.currentThread().getPriority(), ignoreDeadLocked);
		}

		/**
		 * Waits for a task to finish, after giving it a priority.
		 *
		 * @param <E> the type of the code executed by the task
		 * @param <T> the type of the task
		 * @param task the task
		 * @param priority the priority to give to the task
		 * @param ignoreDeadLocked {@code true} to stop waiting if the task is probably dead locked, instead of throwing
		 * a {@link TaskStateException}
		 * @return this group
		 */
		public <E, T extends TaskAbst<E, T>> Group waitFor(T task, int priority, boolean ignoreDeadLocked) {
			if (task.getPriority() != priority) {
				task.changePriority(priority);
			}
			task.waitForFinish(ignoreDeadLocked, false);
			return this;
		}

		/**
		 * Logs the information about the tasks in the queues and in execution of all the executors, if there are tasks.
		 *
		 * @return this group
		 */
		public Group logInfo() {
			String loggableMessage = getInfoAsString();
			loggableMessage = getInfoAsString();
			if (!loggableMessage.isEmpty()) {
				ManagedLoggerRepository.logInfo(getClass()::getName, loggableMessage);
			}
			return this;
		}

		/**
		 * Returns the information about the tasks in the queues and in execution of all the executors.
		 *
		 * @return the information, or an empty string if there are no tasks
		 */
		public String getInfoAsString() {
			StringBuffer loggableMessage = new StringBuffer("");
			for (Entry<Integer, QueuedTaskExecutor> queuedTasksExecutorBox : queuedTasksExecutors.entrySet()) {
				loggableMessage.append(queuedTasksExecutorBox.getValue().getInfoAsString());
			}
			return loggableMessage.toString();
		}

		/**
		 * Aborts a task that has not started yet, in the executor that has it.
		 *
		 * @param <E> the type of the code executed by the task
		 * @param <T> the type of the task
		 * @param task the task
		 * @return {@code true} if the task has been aborted
		 */
		public <E, T extends TaskAbst<E, T>> boolean abort(T task) {
			for (Entry<Integer, QueuedTaskExecutor> queuedTasksExecutorBox : queuedTasksExecutors.entrySet()) {
				if (queuedTasksExecutorBox.getValue().abort(task)) {
					return true;
				}
			}
			return false;
		}

		/**
		 * Aborts a task that has not started yet or stops its thread, together with the tasks created by that thread,
		 * in the executor that has it.
		 *
		 * @param <E> the type of the code executed by the task
		 * @param <T> the type of the task
		 * @param task the task
		 * @return {@code true} if the task has been aborted or terminated before completing its execution
		 * @deprecated stopping a thread is inherently unsafe, and from Java 20 the thread is only interrupted: use
		 * {@link TaskAbst#interrupt()}
		 */
		@Deprecated/*(since="12.60.0")*/
		public <E, T extends TaskAbst<E, T>> boolean kill(T task) {
			for (Entry<Integer, QueuedTaskExecutor> queuedTasksExecutorBox : queuedTasksExecutors.entrySet()) {
				if (queuedTasksExecutorBox.getValue().kill(task)) {
					return true;
				}
			}
			return false;
		}

		/**
		 * Returns the tasks in execution in all the executors.
		 *
		 * @return the tasks in execution
		 */
		public Collection<TaskAbst<?, ?>> getAllTasksInExecution() {
			Collection<TaskAbst<?, ?>> tasksInExecution = new HashSet<>();
			for (Entry<Integer, QueuedTaskExecutor> queuedTasksExecutorBox : queuedTasksExecutors.entrySet()) {
				tasksInExecution.addAll(
					queuedTasksExecutorBox.getValue().tasksInExecution.keySet()
				);
			}
			return tasksInExecution;
		}

		/**
		 * Starts again the monitoring of all the tasks: if the monitoring has never been configured with
		 * {@link #startAllTasksMonitoring(TasksMonitorer.Config)}, it throws an {@link Exception}, even though it does
		 * not declare it.
		 *
		 * @return this group
		 */
		public Group startAllTasksMonitoring() {
			TasksMonitorer allTasksMonitorer = this.allTasksMonitorer;
			if (allTasksMonitorer != null) {
				allTasksMonitorer.start();
				return this;
			}
			return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("All tasks monitorer has not been configured");
		}

		/**
		 * Stops the monitoring of all the tasks.
		 *
		 * @return this group
		 */
		public Group stopAllTasksMonitoring() {
			TasksMonitorer allTasksMonitorer = this.allTasksMonitorer;
			if (allTasksMonitorer != null) {
				allTasksMonitorer.stop();
			}
			return this;
		}

		/**
		 * Shuts down all the executors, ending with the one of the priority of the current thread, and the monitoring
		 * of the tasks. If no task has been created yet, the executors are never created.
		 *
		 * @param waitForTasksTermination {@code true} to execute the tasks in the queues before shutting down
		 * @return {@code true} if the group has been shut down, {@code false} if it can be shut down only from the
		 * class that created it
		 */
		public boolean shutDown(boolean waitForTasksTermination) {
			//Implemented deferred initialization (since 10.0.0, the previous version is 9.5.2)
			Synchronizer.execute(getOperationId("initialization"), () -> {
				if (initializator != null) {
					initializator = null;
					return;
				}
				QueuedTaskExecutor lastToBeWaitedFor = getByPriority(java.lang.Thread.currentThread().getPriority());
				for (Entry<Integer, QueuedTaskExecutor> queuedTasksExecutorBox : queuedTasksExecutors.entrySet()) {
					QueuedTaskExecutor queuedTasksExecutor = queuedTasksExecutorBox.getValue();
					if (queuedTasksExecutor != lastToBeWaitedFor) {
						queuedTasksExecutor.shutDown(waitForTasksTermination);
					}
				}
				lastToBeWaitedFor.shutDown(waitForTasksTermination);
				allTasksMonitorer.close(waitForTasksTermination);
				allTasksMonitorer = null;
				queuedTasksExecutors.clear();
				queuedTasksExecutors = null;
			});
			return true;
		}
	}

}
