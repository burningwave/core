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
package org.burningwave.core.io;

import static org.burningwave.core.assembler.StaticComponentContainer.Cache;
import static org.burningwave.core.assembler.StaticComponentContainer.Paths;
import static org.burningwave.core.assembler.StaticComponentContainer.Streams;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.ByteBuffer;

import org.burningwave.core.Component;
import org.burningwave.core.function.Executor;

/**
 * A {@link java.io.FileInputStream} that keeps the absolute path of its file and reads the whole content into a byte
 * array or a {@link ByteBuffer}. It is opened with the {@code create} methods, which throw a
 * {@link FileSystemItemNotFoundException} instead of a {@link java.io.FileNotFoundException}.
 */
public class FileInputStream extends java.io.FileInputStream implements Component {

	private String absolutePath;


	private FileInputStream(File file) throws FileNotFoundException {
		super(file);
		this.absolutePath = Paths.clean(file.getAbsolutePath());
	}

	private FileInputStream(String absolutePath) throws FileNotFoundException {
		this(absolutePath != null ? new File(absolutePath) : null);
	}

	/**
	 * Opens a stream that reads a file.
	 *
	 * @param file the file
	 * @return the new stream
	 * @throws FileSystemItemNotFoundException if the file does not exist, is a folder or cannot be opened
	 */
	public static FileInputStream create(File file) {
		try {
			return new FileInputStream(file);
		} catch (java.io.FileNotFoundException exc) {
			throw new FileSystemItemNotFoundException(exc);
		}
	}

	/**
	 * Opens a stream that reads the file with the given absolute path.
	 *
	 * @param absolutePath the absolute path of the file
	 * @return the new stream
	 * @throws FileSystemItemNotFoundException if the file does not exist, is a folder or cannot be opened
	 */
	public static FileInputStream create(String absolutePath) {
		try {
			return new FileInputStream(absolutePath);
		} catch (java.io.FileNotFoundException exc) {
			throw new FileSystemItemNotFoundException(exc);
		}
	}

	/**
	 * Closes the stream: an {@link java.io.IOException} is thrown even though it is not declared.
	 */
	@Override
	public void close() {
		Executor.run(() -> super.close());
		absolutePath = null;
	}

	/**
	 * Returns the absolute path of the file, cleaned with {@link org.burningwave.core.Strings.Paths#clean(String)}.
	 *
	 * @return the absolute path of the file, or {@code null} after the stream has been closed
	 */
	public String getAbsolutePath() {
		return this.absolutePath;
	}

	/**
	 * Reads the remaining content of the stream into a byte array.
	 *
	 * @return the content read
	 */
	public byte[] toByteArray() {
		return Streams.toByteArray(this);
	}

	/**
	 * Returns the content of the file from the cache of the contents, where it is stored by absolute path: if the
	 * content is not in the cache, it reads the remaining content of the stream and stores it there.
	 *
	 * @return the content of the file
	 */
	public ByteBuffer toByteBuffer() {
		return Cache.pathForContents.getOrUploadIfAbsent(
			absolutePath, () ->
			Streams.toByteBuffer(this)
		);
	}
}