package org.burningwave.core;


import static org.burningwave.core.assembler.StaticComponentContainer.BackgroundExecutor;
import static org.burningwave.core.assembler.StaticComponentContainer.Fields;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.ThreadSupplier;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.burningwave.core.concurrent.QueuedTaskExecutor;
import org.burningwave.core.function.Executor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledForJreRange;
import org.junit.jupiter.api.condition.JRE;

public class BackgroundExecutorTest extends BaseTest {


	@Test
	@EnabledForJreRange(max = JRE.JAVA_19)
	public void killTestOne() {
		testDoesNotThrow(() -> {
			assertTrue(
				BackgroundExecutor.createTask(() -> {
					while(true) {}
				}).submit()
				.waitForStarting()
				.kill()
				.waitForTerminatedThreadNotAlive(100, 3000)
				.isTerminatedThreadNotAlive()
			);
		});
	}

	//@Test
	public void stressTestOne() {
		testDoesNotThrow(() -> {
			AtomicInteger remainedRequestCountWrapper = new AtomicInteger(100_000_000);
			Random random = new Random();
			Collection<QueuedTaskExecutor.Task> tasks = new LinkedHashSet<>();
			for (int i = 0; i < 10; i++) {
				tasks.add(
					BackgroundExecutor.createTask(tsk -> {
						while (remainedRequestCountWrapper.get() > 0) {
							BackgroundExecutor.createTask(task -> {
								int remainedRequestCount = remainedRequestCountWrapper.getAndDecrement();
								if (remainedRequestCount % 100_000 == 0) {
									ManagedLoggerRepository.logInfo(getClass()::getName, "Remained iteration: {}", remainedRequestCount);
								}
							}, random.ints(Thread.NORM_PRIORITY, Thread.MAX_PRIORITY + 1).findFirst().getAsInt()).submit();
						}
					}).submit()
				);
			}
			tasks.forEach(QueuedTaskExecutor.Task::waitForFinish);
		});
	}

	//@Test
	public void stressTestTwo() {
		testDoesNotThrow(() -> {
			int remainedRequestCount = 100_000_000;
			Random random = new Random();
			while (remainedRequestCount-- > 0) {
				final int remainedRequestCountTemp = remainedRequestCount;
				BackgroundExecutor.createTask(task -> {
					if (remainedRequestCountTemp % 100_000 == 0) {
						ManagedLoggerRepository.logInfo(getClass()::getName, "Remained iteration: {}", remainedRequestCountTemp);
					}
				}, random.ints(Thread.NORM_PRIORITY, Thread.MAX_PRIORITY + 1).findFirst().getAsInt()).submit();
			}
		});
	}

	@Test
	@EnabledForJreRange(max = JRE.JAVA_19)
	public void killTestTwo() {
		testDoesNotThrow(() -> {
			AtomicBoolean executed = new AtomicBoolean(false);
			AtomicReference<QueuedTaskExecutor.Task> mainTaskWrapper = new AtomicReference<>();
			QueuedTaskExecutor.Task childTask = BackgroundExecutor.createTask(task -> {
				Thread.sleep(2500);
				mainTaskWrapper.get().kill();
				while(true){}
			});
			mainTaskWrapper.set(BackgroundExecutor.createTask(task -> {
				childTask.runOnlyOnce(
					UUID.randomUUID().toString(), executed::get
				).submit();
				Thread.sleep(5000);
				executed.set(true);
			}).runOnlyOnce(
				UUID.randomUUID().toString(), executed::get
			).submit().waitForStarting());
			assertTrue(
				mainTaskWrapper.get().getInfoAsString(),
				mainTaskWrapper.get().waitForTerminatedThreadNotAlive(100, 3000).isTerminatedThreadNotAlive() && !executed.get()
			);
			assertTrue(
				childTask.getInfoAsString(),
				childTask.waitForTerminatedThreadNotAlive(100, 3000).isTerminatedThreadNotAlive()
			);
		});
	}

	@Test
	public void suspendAfterExecutingQueuedTasksTestOne() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - suspendAfterExecutingQueuedTasksTestOne", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			try {
				AtomicInteger executedTaskCount = new AtomicInteger();
				for (int i = 0; i < 10; i++) {
					queuedTaskExecutor.createTask(() -> {
						Thread.sleep(50);
						executedTaskCount.incrementAndGet();
					}).submit();
				}
				queuedTaskExecutor.suspend(false, true);
				assertTrue(
					executedTaskCount.get() + " of the 10 tasks submitted before the suspension have been executed",
					executedTaskCount.get() == 10
				);
				AtomicBoolean taskSubmittedDuringSuspensionExecuted = new AtomicBoolean();
				QueuedTaskExecutor.Task taskSubmittedDuringSuspension = queuedTaskExecutor.createTask(() ->
					taskSubmittedDuringSuspensionExecuted.set(true)
				).submit();
				Thread.sleep(500);
				assertTrue("A task has been launched during the suspension", !taskSubmittedDuringSuspensionExecuted.get());
				queuedTaskExecutor.suspend(false, true);
				assertTrue("A task has been launched by the suspension of a suspended executor", !taskSubmittedDuringSuspensionExecuted.get());
				queuedTaskExecutor.resumeFromSuspension();
				assertTrue(
					"The task submitted during the suspension has not been executed after resuming",
					taskSubmittedDuringSuspension.waitForFinish().wasExecuted()
				);
			} finally {
				queuedTaskExecutor.shutDown(true);
			}
		});
	}

	@Test
	public void shutDownAfterExecutingQueuedTasksTestOne() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - shutDownAfterExecutingQueuedTasksTestOne", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			AtomicInteger executedTaskCount = new AtomicInteger();
			for (int i = 0; i < 100; i++) {
				queuedTaskExecutor.createTask(() -> executedTaskCount.incrementAndGet()).submit();
			}
			assertTrue("The executor has not been shut down", queuedTaskExecutor.shutDown(true));
			assertTrue(
				executedTaskCount.get() + " of the 100 tasks submitted before the shut down have been executed",
				executedTaskCount.get() == 100
			);
		});
	}

	@Test
	public void shutDownAfterExecutingQueuedTasksTestTwo() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - shutDownAfterExecutingQueuedTasksTestTwo", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			CountDownLatch parentTaskStarted = new CountDownLatch(1);
			AtomicBoolean childTaskExecuted = new AtomicBoolean();
			QueuedTaskExecutor.Task parentTask = queuedTaskExecutor.createTask(() -> {
				parentTaskStarted.countDown();
				Thread.sleep(500);
				queuedTaskExecutor.createTask(() -> childTaskExecuted.set(true)).submit().waitForFinish();
			}).submit();
			parentTaskStarted.await();
			AtomicReference<Throwable> shutDownException = new AtomicReference<>();
			Thread shutDownThread = new Thread(() -> {
				try {
					queuedTaskExecutor.shutDown(true);
				} catch (Throwable exc) {
					shutDownException.set(exc);
				}
			}, getClass().getSimpleName() + " - shutDownAfterExecutingQueuedTasksTestTwo - shut down");
			shutDownThread.setDaemon(true);
			shutDownThread.start();
			shutDownThread.join(30000);
			assertTrue("The shut down is dead locked", !shutDownThread.isAlive());
			assertTrue("The shut down has thrown " + shutDownException.get(), shutDownException.get() == null);
			assertTrue(
				"The task in execution during the shut down or the task it has submitted has not been executed",
				parentTask.wasExecuted() && childTaskExecuted.get()
			);
		});
	}

	@Test
	public void closeTestOne() {
		testDoesNotThrow(() -> {
			AtomicInteger executedTaskCount = new AtomicInteger();
			try (QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - closeTestOne", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			)) {
				for (int i = 0; i < 100; i++) {
					queuedTaskExecutor.createTask(() -> executedTaskCount.incrementAndGet()).submit();
				}
			}
			assertTrue(
				executedTaskCount.get() + " of the 100 tasks submitted before closing the executor have been executed",
				executedTaskCount.get() == 100
			);
		});
	}

	@Test
	public void waitForFinishOfNotSubmittedTaskTestOne() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - waitForFinishOfNotSubmittedTaskTestOne", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			try {
				String exceptionMessage = null;
				try {
					queuedTaskExecutor.createTask(() -> {}).waitForFinish();
				} catch (org.burningwave.core.concurrent.TaskStateException exc) {
					exceptionMessage = exc.getMessage();
				}
				assertTrue(
					"Unexpected message without the tracking of the creation of the tasks: " + exceptionMessage,
					exceptionMessage != null && exceptionMessage.endsWith(" is not submitted")
				);
				queuedTaskExecutor.setTasksCreationTrackingFlag(true);
				exceptionMessage = null;
				try {
					queuedTaskExecutor.createTask(() -> {}).waitForFinish();
				} catch (org.burningwave.core.concurrent.TaskStateException exc) {
					exceptionMessage = exc.getMessage();
				}
				assertTrue(
					"Unexpected message with the tracking of the creation of the tasks: " + exceptionMessage,
					exceptionMessage != null && exceptionMessage.contains(" is not submitted and was created at:") &&
					exceptionMessage.contains(getClass().getName())
				);
			} finally {
				queuedTaskExecutor.shutDown(false);
			}
		});
	}

	@Test
	public void interruptTestOne() {
		testDoesNotThrow(() -> {
			AtomicBoolean executed = new AtomicBoolean();
			assertTrue(
				!BackgroundExecutor.createTask(() -> {
					Thread.sleep(10000);
					executed.set(true);
				}).runOnlyOnce(
					UUID.randomUUID().toString(), executed::get
				).submit()
				.waitForStarting()
				.interrupt()
				.waitForFinish()
				.wasExecuted()
			);
		});
	}

	@Test
	public void suspendTestOne() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - suspendTestOne", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			try {
				AtomicBoolean taskInExecutionEnded = new AtomicBoolean();
				queuedTaskExecutor.createTask(() -> {
					Thread.sleep(500);
					taskInExecutionEnded.set(true);
				}).submit().waitForStarting();
				queuedTaskExecutor.suspend(true, true);
				assertTrue("The suspension has not waited for the task in execution", taskInExecutionEnded.get());
				AtomicBoolean taskSubmittedDuringSuspensionExecuted = new AtomicBoolean();
				QueuedTaskExecutor.Task taskSubmittedDuringSuspension = queuedTaskExecutor.createTask(() ->
					taskSubmittedDuringSuspensionExecuted.set(true)
				).submit();
				Thread.sleep(500);
				assertTrue("A task has been launched during the suspension", !taskSubmittedDuringSuspensionExecuted.get());
				queuedTaskExecutor.resumeFromSuspension();
				assertTrue("The task submitted during the suspension has not been executed after resuming", taskSubmittedDuringSuspension.waitForFinish().wasExecuted());
			} finally {
				queuedTaskExecutor.shutDown(false);
			}
		});
	}

	@Test
	public void shutDownTestOne() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - shutDownTestOne", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			CountDownLatch parentTaskStarted = new CountDownLatch(1);
			CountDownLatch childTaskSubmissionEnabled = new CountDownLatch(1);
			AtomicReference<QueuedTaskExecutor.Task> childTaskWrapper = new AtomicReference<>();
			AtomicBoolean childTaskExecuted = new AtomicBoolean();
			QueuedTaskExecutor.Task parentTask = queuedTaskExecutor.createTask(task -> {
				parentTaskStarted.countDown();
				childTaskSubmissionEnabled.await();
				childTaskWrapper.set(queuedTaskExecutor.createTask(() -> childTaskExecuted.set(true)).submit());
				childTaskWrapper.get().waitForFinish();
			}).submit();
			parentTaskStarted.await();
			Thread shutDownThread = new Thread(() ->
				queuedTaskExecutor.shutDown(false),
				getClass().getSimpleName() + " - shutDownTestOne - shut down"
			);
			shutDownThread.setDaemon(true);
			shutDownThread.start();
			assertTrue(
				"The shut down has not started waiting for the tasks in execution",
				waitUntilIn(shutDownThread, Thread.State.WAITING, "waitForTasksInExecutionEnding", 30000)
			);
			childTaskSubmissionEnabled.countDown();
			shutDownThread.join(30000);
			boolean shutDownCompleted = !shutDownThread.isAlive();
			if (!shutDownCompleted) {
				Executor.runAndIgnoreExceptions(parentTask::interrupt);
			}
			assertTrue("The shut down is dead locked", shutDownCompleted);
			assertTrue("The parent task has not finished", parentTask.hasFinished());
			assertTrue(
				"The child task submitted during the shut down has not been aborted",
				childTaskWrapper.get().isAborted() && !childTaskExecuted.get()
			);
		});
	}

	@Test
	public void shutDownTestTwo() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - shutDownTestTwo", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			queuedTaskExecutor.shutDown(false);
			AtomicBoolean executed = new AtomicBoolean();
			QueuedTaskExecutor.Task task = queuedTaskExecutor.createTask(() -> executed.set(true)).submit();
			task.waitForFinish(5000);
			assertTrue("The task submitted after the shut down has not been aborted", task.isAborted() && !executed.get());
		});
	}

	@Test
	public void suspendTestTwo() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - suspendTestTwo", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			try {
				queuedTaskExecutor.suspend(true, true);
				AtomicBoolean taskSubmittedDuringSuspensionExecuted = new AtomicBoolean();
				QueuedTaskExecutor.Task taskSubmittedDuringSuspension = queuedTaskExecutor.createTask(() ->
					taskSubmittedDuringSuspensionExecuted.set(true)
				).submit();
				Thread suspensionThread = new Thread(() ->
					queuedTaskExecutor.suspend(true, true),
					getClass().getSimpleName() + " - suspendTestTwo - suspension"
				);
				suspensionThread.setDaemon(true);
				suspensionThread.start();
				suspensionThread.join(30000);
				assertTrue("The suspension of a suspended executor is dead locked", !suspensionThread.isAlive());
				Thread.sleep(500);
				assertTrue("A task has been launched during the suspension", !taskSubmittedDuringSuspensionExecuted.get());
				queuedTaskExecutor.resumeFromSuspension();
				assertTrue(
					"The task submitted during the suspension has not been executed after resuming",
					taskSubmittedDuringSuspension.waitForFinish(30000).wasExecuted()
				);
			} finally {
				queuedTaskExecutor.shutDown(true);
			}
		});
	}

	@Test
	public void shutDownTestThree() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - shutDownTestThree", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			queuedTaskExecutor.suspend(false, true);
			AtomicBoolean executed = new AtomicBoolean();
			QueuedTaskExecutor.Task task = queuedTaskExecutor.createTask(() -> executed.set(true)).submit();
			Thread shutDownThread = new Thread(() ->
				queuedTaskExecutor.shutDown(false),
				getClass().getSimpleName() + " - shutDownTestThree - shut down"
			);
			shutDownThread.setDaemon(true);
			shutDownThread.start();
			shutDownThread.join(30000);
			assertTrue("The shut down of a suspended executor is dead locked", !shutDownThread.isAlive());
			assertTrue("The task submitted during the suspension has not been aborted", task.isAborted() && !executed.get());
		});
	}

	@Test
	public void resumeFromSuspensionTestOne() {
		testDoesNotThrow(() -> {
			QueuedTaskExecutor queuedTaskExecutor = QueuedTaskExecutor.create(
				getClass().getSimpleName() + " - resumeFromSuspensionTestOne", ThreadSupplier, Thread.NORM_PRIORITY, true, false
			);
			try {
				Object resumeCallerMutex = Fields.getDirect(queuedTaskExecutor, "resumeCallerMutex");
				Thread tasksLauncher = Fields.getDirect(queuedTaskExecutor, "tasksLauncher");
				Thread suspensionThread = new Thread(() ->
					queuedTaskExecutor.suspend(true, true),
					getClass().getSimpleName() + " - resumeFromSuspensionTestOne - suspension"
				);
				suspensionThread.setDaemon(true);
				synchronized (resumeCallerMutex) {
					suspensionThread.start();
					assertTrue(
						"The launcher has not started the suspension",
						waitUntilIn(tasksLauncher, Thread.State.BLOCKED, "checkAndNotifySuspension", 30000)
					);
					queuedTaskExecutor.resumeFromSuspension();
				}
				suspensionThread.join(30000);
				assertTrue("The suspension has not ended", !suspensionThread.isAlive());
				AtomicBoolean executed = new AtomicBoolean();
				queuedTaskExecutor.createTask(() -> executed.set(true)).submit().waitForFinish(30000);
				assertTrue("The launching has not been resumed", executed.get());
			} finally {
				queuedTaskExecutor.resumeFromSuspension();
				queuedTaskExecutor.shutDown(true);
			}
		});
	}

	private boolean waitUntilIn(Thread thread, Thread.State state, String methodName, long timeout) throws InterruptedException {
		long startTime = System.currentTimeMillis();
		while ((System.currentTimeMillis() - startTime) < timeout) {
			if (state.equals(thread.getState()) &&
				Arrays.stream(thread.getStackTrace()).anyMatch(stackTraceElement -> stackTraceElement.getMethodName().equals(methodName))
			) {
				return true;
			}
			Thread.sleep(10);
		}
		return false;
	}

}
