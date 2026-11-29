package org.burningwave.core;


import static org.burningwave.core.assembler.StaticComponentContainer.BackgroundExecutor;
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
				waitUntilWaitingIn(shutDownThread, "waitForTasksInExecutionEnding", 30000)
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

	private boolean waitUntilWaitingIn(Thread thread, String methodName, long timeout) throws InterruptedException {
		long startTime = System.currentTimeMillis();
		while ((System.currentTimeMillis() - startTime) < timeout) {
			if (Thread.State.WAITING.equals(thread.getState()) &&
				Arrays.stream(thread.getStackTrace()).anyMatch(stackTraceElement -> stackTraceElement.getMethodName().equals(methodName))
			) {
				return true;
			}
			Thread.sleep(10);
		}
		return false;
	}

}
