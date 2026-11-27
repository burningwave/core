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

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;


/**
 * Utility methods for streams and files: it reads streams into byte arrays, buffers and text, writes files and
 * recognizes archives and class files from the first bytes of their content. The component is supplied by
 * {@link org.burningwave.core.assembler.StaticComponentContainer#Streams}.
 */
public interface Streams {

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Streams}.
	 *
	 * @return the new component
	 */
	public static Streams create() {
		return new StreamsImpl();
	}

	/**
	 * Tells whether a file is a zip based archive, such as a jar file, or a jmod file, from its first bytes.
	 *
	 * @param file the file
	 * @return {@code true} if the file is an archive
	 * @throws IOException if the file cannot be read
	 */
	public boolean isArchive(File file) throws IOException;

	/**
	 * Tells whether a file is a jmod file, from its first bytes.
	 *
	 * @param file the file
	 * @return {@code true} if the file is a jmod file
	 * @throws IOException if the file cannot be read
	 */
	public boolean isJModArchive(File file) throws IOException;

	/**
	 * Tells whether a file is a class file, from its first bytes.
	 *
	 * @param file the file
	 * @return {@code true} if the file is a class file
	 * @throws IOException if the file cannot be read
	 */
	public boolean isClass(File file) throws IOException;

	/**
	 * Tells whether some content is a zip based archive, such as a jar file, or a jmod file, from its first bytes.
	 *
	 * @param bytes the content
	 * @return {@code true} if the content is an archive
	 */
	public boolean isArchive(ByteBuffer bytes);

	/**
	 * Tells whether some content is a jmod file, from its first bytes.
	 *
	 * @param bytes the content
	 * @return {@code true} if the content is a jmod file
	 */
	public boolean isJModArchive(ByteBuffer bytes);

	/**
	 * Tells whether some content is a class file, from its first bytes.
	 *
	 * @param bytes the content
	 * @return {@code true} if the content is a class file
	 */
	public boolean isClass(ByteBuffer bytes);

	/**
	 * Tells whether the first four bytes of a file, read as an integer, match a predicate.
	 *
	 * @param file the file
	 * @param predicate the predicate
	 * @return {@code true} if the file is longer than four bytes and its first four bytes match the predicate
	 * @throws IOException if the file cannot be read
	 */
	public boolean is(File file, Predicate<Integer> predicate) throws IOException;

	/**
	 * Reads an input stream into a byte array.
	 *
	 * @param inputStream the input stream
	 * @return the bytes read
	 */
	public byte[] toByteArray(InputStream inputStream);

	/**
	 * Reads an input stream into a byte buffer.
	 *
	 * @param inputStream the input stream
	 * @param size the initial size of the buffer
	 * @return the buffer with the bytes read
	 */
	public ByteBuffer toByteBuffer(InputStream inputStream, int size);

	/**
	 * Reads an input stream into a byte buffer of the default size of the
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#BufferHandler BufferHandler}.
	 *
	 * @param inputStream the input stream
	 * @return the buffer with the bytes read
	 */
	public ByteBuffer toByteBuffer(InputStream inputStream);

	/**
	 * Loads properties from an input stream, as a properties file, into a map.
	 *
	 * @param inputStreamSupplier the supplier of the input stream
	 * @param map the map that receives the properties
	 */
	public void feelPropertiesMap(Supplier<InputStream> inputStreamSupplier, Map<?, ?> map);

	/**
	 * Loads properties from an input stream, as a properties file, into a map.
	 *
	 * @param inputStream the input stream
	 * @param map the map that receives the properties
	 */
	public void feelPropertiesMap(InputStream inputStream, Map<?, ?> map);

	/**
	 * Reads an input stream as text.
	 *
	 * @param inputStream the input stream
	 * @return the text read
	 */
	public StringBuffer getAsStringBuffer(InputStream inputStream);

	/**
	 * Copies an input stream into an output stream.
	 *
	 * @param input the input stream
	 * @param output the output stream
	 */
	public void copy(InputStream input, OutputStream output);

	/**
	 * Writes bytes to a file, replacing it if it exists and creating its folders if needed.
	 *
	 * @param fileAbsolutePath the absolute path of the file
	 * @param bytes the bytes
	 * @return the file written
	 */
	public FileSystemItem store(String fileAbsolutePath, byte[] bytes);

	/**
	 * Writes the content of a byte buffer to a file, replacing it if it exists and creating its folders if needed.
	 *
	 * @param fileAbsolutePath the absolute path of the file
	 * @param bytes the content
	 * @return the file written
	 */
	public FileSystemItem store(String fileAbsolutePath, ByteBuffer bytes);

}
