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
import static org.burningwave.core.assembler.StaticComponentContainer.Strings;
import static org.burningwave.core.assembler.StaticComponentContainer.ThreadHolder;

import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.burningwave.core.Closeable;
import org.burningwave.core.function.ThrowingConsumer;
import org.burningwave.core.function.ThrowingFunction;
import org.burningwave.core.function.ThrowingRunnable;
import org.burningwave.core.function.ThrowingSupplier;


/**
 * Executes code in mutual exclusion by id: each id has a {@link Mutex}, which is created when it is needed and removed
 * when no thread uses it anymore. The synchronizer can also log periodically the state of all the threads. The
 * component is supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#Synchronizer}.
 * <p>
 * For example:
 * <pre>{@code
 * Synchronizer.execute("cache_" + key, () -> {
 *     //code executed by one thread at a time for each key
 * });
 * }</pre>
 */
public class Synchronizer implements Closeable {
	Map<String, Mutex> mutexes;
	String name;
	ThreadsMonitorer allThreadsMonitorer;

	private Synchronizer(String name) {
		this.name = name;
		mutexes = new ConcurrentHashMap<>();
	}

	/**
	 * Creates a synchronizer. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Synchronizer}.
	 *
	 * @param name the name of the synchronizer, used in the name of the thread that logs the state of the threads; it
	 * can be {@code null}
	 * @param undestroyable {@code true} if the synchronizer can be closed only from the class that created it: the
	 * calls from the other classes are ignored
	 * @return the new synchronizer
	 */
	public static Synchronizer create(String name, boolean undestroyable) {
		if (undestroyable) {
			return new Synchronizer(name) {
				StackTraceElement[] stackTraceOnCreation = Thread.currentThread().getStackTrace();
				@Override
				public void close() {
					if (Methods.retrieveExternalCallerInfo().getClassName().equals(Methods.retrieveExternalCallerInfo(stackTraceOnCreation).getClassName())) {
						super.close();
					}
				}
			};
		} else {
			return new Synchronizer(name);
		}
	}

	/**
	 * Returns the mutex with an id, creating it if it does not exist, and counts the caller among its clients: the
	 * caller must close the mutex after using it, and the mutex is removed when its last client closes it.
	 *
	 * @param id the id of the mutex
	 * @return the mutex
	 */
	public Mutex getMutex(String id) {
		Mutex newMutex = this.new Mutex(id);
		while (true) {
			Mutex oldMutex = mutexes.putIfAbsent(id, newMutex);
	        if (oldMutex == null) {
		        return newMutex;
	        }
	        if (++oldMutex.clientsCount > 1 && mutexes.get(id) == oldMutex) {
	        	return oldMutex;
        	}
        	//logWarn("Unvalid mutex with id \"{}\": a new mutex will be created", id);
        	continue;
		}
    }

	/**
	 * Executes code while holding the mutex with an id.
	 *
	 * @param id the id of the mutex
	 * @param executable the code to execute
	 */
	public void execute(String id, Runnable executable) {
		try (Mutex mutex = getMutex(id);) {
			synchronized (mutex) {
				executable.run();
			}
		}
	}

	/**
	 * Executes code, which receives the mutex, while holding the mutex with an id.
	 *
	 * @param <E> the type of the exception that the method declares
	 * @param id the id of the mutex
	 * @param executable the code to execute
	 * @throws E never, because the code cannot throw checked exceptions
	 */
	public <E extends Throwable> void execute(String id, Consumer<Mutex> executable) throws E {
		try (Mutex mutex = getMutex(id);) {
			synchronized (mutex) {
				executable.accept(mutex);
			}
		}
	}

	/**
	 * Executes code that can throw an exception while holding the mutex with an id.
	 *
	 * @param <E> the type of the exception that the code can throw
	 * @param id the id of the mutex
	 * @param executable the code to execute
	 * @throws E if the code throws it
	 */
	public <E extends Throwable> void executeThrower(String id, ThrowingRunnable<E> executable) throws E {
		try (Mutex mutex = getMutex(id);) {
			synchronized (mutex) {
				executable.run();
			}
		}
	}

	/**
	 * Executes code that receives the mutex and can throw an exception, while holding the mutex with an id.
	 *
	 * @param <E> the type of the exception that the code can throw
	 * @param id the id of the mutex
	 * @param executable the code to execute
	 * @throws E if the code throws it
	 */
	public <E extends Throwable> void executeThrower(String id, ThrowingConsumer<Mutex, E> executable) throws E {
		try (Mutex mutex = getMutex(id);) {
			synchronized (mutex) {
				executable.accept(mutex);
			}
		}
	}

	/**
	 * Executes code that returns a value while holding the mutex with an id.
	 *
	 * @param <T> the type of the value
	 * @param id the id of the mutex
	 * @param executable the code to execute
	 * @return the value returned by the code
	 */
	public <T> T execute(String id, Supplier<T> executable) {
		try (Mutex mutex = getMutex(id);) {
			synchronized (mutex) {
				return executable.get();
			}
		}
	}

	/**
	 * Executes code that returns a value and can throw an exception, while holding the mutex with an id.
	 *
	 * @param <T> the type of the value
	 * @param <E> the type of the exception that the code can throw
	 * @param id the id of the mutex
	 * @param executable the code to execute
	 * @return the value returned by the code
	 * @throws E if the code throws it
	 */
	public <T, E extends Throwable> T executeThrower(String id, ThrowingSupplier<T, E> executable) throws E {
		try (Mutex mutex = getMutex(id);) {
			synchronized (mutex) {
				return executable.get();
			}
		}
	}

	/**
	 * Executes code that receives the mutex, returns a value and can throw an exception, while holding the mutex with
	 * an id.
	 *
	 * @param <T> the type of the value
	 * @param <E> the type of the exception that the code can throw
	 * @param id the id of the mutex
	 * @param executable the code to execute
	 * @return the value returned by the code
	 * @throws E if the code throws it
	 */
	public <T, E extends Throwable> T executeThrower(String id, ThrowingFunction<Mutex, T, E> executable) throws E {
		try (Mutex mutex = getMutex(id);) {
			synchronized (mutex) {
				return executable.apply(mutex);
			}
		}
	}

	/**
	 * Removes all the mutexes.
	 */
	public void clear() {
		mutexes.clear();
	}

	/**
	 * Stops the logging of the state of the threads and removes all the mutexes.
	 */
	@Override
	public void close() {
		if (this.allThreadsMonitorer != null) {
			this.allThreadsMonitorer.close();
			this.allThreadsMonitorer = null;
		}
		clear();
		mutexes = null;
	}

	/**
	 * Logs the stack traces of all the threads and the number of mutexes, which are also listed with the number of
	 * their clients if requested.
	 *
	 * @param logMutexes {@code true} to list the mutexes
	 */
	public void logAllThreadsState(boolean logMutexes) {
		ManagedLoggerRepository.logInfo(
			() -> this.getClass().getName(),
			getAllThreadsInfoAsString(logMutexes)
		);
	}

	/**
	 * Returns a text with the stack traces of all the threads and the number of mutexes, which are also listed with the
	 * number of their clients if requested.
	 *
	 * @param getMutexesInfo {@code true} to list the mutexes
	 * @return the text
	 */
	public String getAllThreadsInfoAsString(boolean getMutexesInfo) {
		StringBuffer log = new StringBuffer("\n\n");
		log.append("Current threads state: \n\n");
		Iterator<Entry<java.lang.Thread, StackTraceElement[]>> allStackTracesItr = java.lang.Thread.getAllStackTraces().entrySet().iterator();
		while(allStackTracesItr.hasNext()) {
			Map.Entry<java.lang.Thread, StackTraceElement[]> threadAndStackTrace = allStackTracesItr.next();
			log.append("\t" + threadAndStackTrace.getKey());
			log.append(Strings.from(threadAndStackTrace.getValue(), 2));
			if (allStackTracesItr.hasNext()) {
				log.append("\n\n");
			}
		}
		log.append("\n\n\n");
		log.append(
			Strings.compile(
				"Mutexes count: {}",
				mutexes.size()
			)
		);
		if (getMutexesInfo) {
			log.append(
				":\n" +
				IterableObjectHelper.toString(mutexes, key -> key, value -> "" + value.clientsCount + " clients", 1)
			);
		}
		log.append("\n");
		return log.toString();
	}

	/**
	 * Returns all the live threads.
	 *
	 * @return the live threads
	 */
	public Set<java.lang.Thread> getAllThreads() {
		return java.lang.Thread.getAllStackTraces().keySet();
	}

	/**
	 * Starts a thread that logs the state of all the threads periodically, as {@link #logAllThreadsState(boolean)} does
	 * without listing the mutexes.
	 *
	 * @param interval the interval between two logs, in milliseconds
	 */
	public void startAllThreadsMonitoring(Long interval) {
		ThreadsMonitorer allThreadsMonitorer = this.allThreadsMonitorer;
		if (allThreadsMonitorer == null) {
			synchronized(this) {
				allThreadsMonitorer = this.allThreadsMonitorer;
				if (allThreadsMonitorer == null) {
					this.allThreadsMonitorer = new ThreadsMonitorer(this);
				}
			}
		}
		this.allThreadsMonitorer.start(interval);
	}

	/**
	 * Stops the thread that logs the state of all the threads.
	 */
	public void stopAllThreadsMonitoring() {
		stopAllThreadsMonitoring(false);
	}

	/**
	 * Stops the thread that logs the state of all the threads.
	 *
	 * @param waitThreadToFinish not used: the method does not wait for the thread to finish
	 */
	public void stopAllThreadsMonitoring(boolean waitThreadToFinish) {
		ThreadsMonitorer allThreadsMonitorer = this.allThreadsMonitorer;
		if (allThreadsMonitorer != null) {
			allThreadsMonitorer.stop(waitThreadToFinish);
		}
	}

	/**
	 * A mutex of a {@link Synchronizer}, which counts its clients: it is removed from the synchronizer when its last
	 * client closes it.
	 */
	public class Mutex implements java.io.Closeable {
		Mutex(String id) {
			this.id = id;
		}
		String id;
		int clientsCount = 1;

		/**
		 * Releases the mutex for a client: when no client uses it anymore, it is removed from the synchronizer.
		 */
		@Override
		public void close() {
			if (--clientsCount < 1) {
				Synchronizer.this.mutexes.remove(id);
			}
		}
	}

	static class ThreadsMonitorer implements Closeable {
		Synchronizer synchronizer;

		ThreadsMonitorer(Synchronizer synchronizer) {
			this.synchronizer = synchronizer;
		}

		public ThreadsMonitorer start(Long interval) {
			ThreadHolder.startLooping(getName(), true, java.lang.Thread.MIN_PRIORITY, thread -> {
				Thread.waitFor(interval);
				if (thread.isLooping()) {
					synchronizer.logAllThreadsState(false);
				}
			});
			return this;
		}

		private String getName() {
			return Optional.ofNullable(synchronizer.name).map(nm -> nm + " - ").orElseGet(() -> "") + "All threads state logger";
		}

		public void stop(boolean waitThreadToFinish) {
			ThreadHolder.stop(getName());
		}

		@Override
		public void close() {
			close(false);
		}

		public void close(boolean waitForTasksTermination) {
			stop(waitForTasksTermination);
			synchronizer = null;
		}
	}
}
