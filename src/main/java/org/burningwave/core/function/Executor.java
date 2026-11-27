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
package org.burningwave.core.function;


import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;

/**
 * Executes code without declaring the exceptions that it throws: the exceptions are thrown even though they are not
 * declared, logged or ignored.
 */
public interface Executor {


	/**
	 * Executes code and logs the exceptions that it throws, instead of throwing them.
	 *
	 * @param <E> the type of the exception, not used
	 * @param runnable the code to execute
	 */
	static <E extends Throwable> void runAndLogExceptions(ThrowingRunnable<? extends Throwable> runnable) {
    	try {
			runnable.run();
		} catch (Throwable exc) {
			ManagedLoggerRepository.logError(() -> Executor.class.getName(), exc);
		}
	}


	/**
	 * Executes code and ignores the exceptions that it throws.
	 *
	 * @param <E> the type of the exception, not used
	 * @param runnable the code to execute
	 */
	static <E extends Throwable> void runAndIgnoreExceptions(ThrowingRunnable<? extends Throwable> runnable) {
    	try {
			runnable.run();
		} catch (Throwable exc) {

		}
	}

    /**
     * Executes code: the exceptions that it throws are thrown even though they are not declared.
     *
     * @param <E> the type of the exception that the code can throw
     * @param runnable the code to execute
     */
    static <E extends Throwable> void run(ThrowingRunnable<E> runnable) {
		try {
			runnable.run();
		} catch (Throwable exc) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}

    /**
     * Passes an input to a consumer: the exceptions that it throws are thrown even though they are not declared.
     *
     * @param <I> the type of the input
     * @param <E> the type of the exception that the consumer can throw
     * @param consumer the consumer
     * @param input the input
     */
    static <I, E extends Throwable> void accept(ThrowingConsumer<I, E> consumer, I input) {
		try {
			consumer.accept(input);
		} catch (Throwable exc) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}

    static <E extends Throwable> void run(ThrowingRunnable<E> runnable, int attemptsNumber) {
		while (true) {
			try {
				runnable.run();
				return;
			} catch (Throwable exc) {
				if (attemptsNumber <= 1) {
					org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
				}
			}
			--attemptsNumber;
		}
	}

	/**
	 * Executes code that returns a value: the exceptions that it throws are thrown even though they are not declared.
	 *
	 * @param <T> the type of the value
	 * @param <E> the type of the exception that the code can throw
	 * @param supplier the code to execute
	 * @return the value returned by the code
	 */
	static <T, E extends Throwable> T get(ThrowingSupplier<T, ? extends E> supplier) {
		try {
			return supplier.get();
		} catch (Throwable exc) {
			return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}

	static <T, E extends Throwable> T get(ThrowingSupplier<T, ? extends E> supplier, int attemptsNumber) {
		while (true) {
			try {
				return supplier.get();
			} catch (Throwable exc) {
				if (attemptsNumber <= 1) {
					org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
				}
			}
			--attemptsNumber;
		}
	}
}