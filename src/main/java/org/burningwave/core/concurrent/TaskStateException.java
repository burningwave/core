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

import static org.burningwave.core.assembler.StaticComponentContainer.Strings;

import java.util.List;

/**
 * Thrown when a task is not in the state that an operation requires, for example when a task that has not been
 * submitted is waited for: the message describes the task and, if the tracking of the creation of the tasks was
 * enabled when the task was created, where it was created.
 */
public class TaskStateException extends IllegalStateException {

	private static final long serialVersionUID = -6504561450589871045L;

	/**
	 * Creates the exception for a task, with a cause.
	 *
	 * @param task the task
	 * @param message the description of the state of the task
	 * @param exception the cause
	 */
	public TaskStateException(QueuedTaskExecutor.TaskAbst<?, ?> task, String message, Throwable exception) {
		super(buildMessage(task, message), exception);
	}

	/**
	 * Creates the exception for a task.
	 *
	 * @param task the task
	 * @param message the description of the state of the task
	 */
	public TaskStateException(QueuedTaskExecutor.TaskAbst<?, ?> task, String message) {
		super(buildMessage(task, message));
	}

	private static String buildMessage(QueuedTaskExecutor.TaskAbst<?, ?> task, String message) {
		List<StackTraceElement> creatorInfos = task.getCreatorInfos();
		if (creatorInfos == null) {
			return Strings.compile("{} {}", task, message);
		}
		return Strings.compile(
			"{} {} and was created at:{}\nException stacktrace:",
			task,
			message,
			Strings.from(creatorInfos, 1)
		);
	}
}
