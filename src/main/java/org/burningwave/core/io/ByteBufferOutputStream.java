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


import static org.burningwave.core.assembler.StaticComponentContainer.BufferHandler;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;


/**
 * An output stream that writes into a {@link ByteBuffer}, which grows when it does not have enough room: in that case
 * the content is copied into a bigger buffer, allocated in the way set for the
 * {@link org.burningwave.core.assembler.StaticComponentContainer#BufferHandler BufferHandler}, which takes the place of
 * the previous one.
 */
public class ByteBufferOutputStream extends OutputStream {

    private Integer initialCapacity;
    private Integer initialPosition;
    private ByteBuffer buffer;

    /**
     * Creates a stream that writes into a buffer, from its current position. Once the buffer has been replaced by a
     * bigger one, it no longer receives the bytes written, and its position is set back to its initial value.
     *
     * @param buffer the buffer into which the stream writes
     */
    public ByteBufferOutputStream(ByteBuffer buffer) {
        this.buffer = buffer;
        this.initialPosition = BufferHandler.position(buffer);
        this.initialCapacity = BufferHandler.capacity(buffer);
    }

    /**
     * Creates a stream that writes into a new buffer, allocated by the
     * {@link org.burningwave.core.assembler.StaticComponentContainer#BufferHandler BufferHandler}.
     *
     * @param initialCapacity the capacity of the new buffer
     */
    public ByteBufferOutputStream(int initialCapacity) {
        this(BufferHandler.allocate(initialCapacity));
    }

    @Override
	public void write(int b) {
    	buffer = BufferHandler.ensureRemaining(buffer, 1, initialPosition);
        buffer.put((byte) b);
    }

    @Override
	public void write(byte[] bytes, int off, int len) {
    	buffer = BufferHandler.ensureRemaining(buffer, len, initialPosition);
        buffer.put(bytes, off, len);
    }

    /**
     * Writes the remaining bytes of a buffer, whose position moves to its limit.
     *
     * @param sourceBuffer the buffer to write
     */
    public void write(ByteBuffer sourceBuffer) {
    	buffer = BufferHandler.ensureRemaining(buffer, BufferHandler.remaining(sourceBuffer), initialPosition);
        buffer.put(sourceBuffer);
    }

    /**
     * Returns the position of the buffer, at which the next byte will be written.
     *
     * @return the position of the buffer
     */
    public int position() {
        return BufferHandler.position(buffer);
    }

    /**
     * Returns the number of bytes that can be written before the buffer needs to grow.
     *
     * @return the room left in the buffer
     */
    public int remaining() {
        return BufferHandler.remaining(buffer);
    }

    /**
     * Returns the limit of the buffer.
     *
     * @return the limit of the buffer
     */
    public int limit() {
        return BufferHandler.limit(buffer);
    }

    /**
     * Moves the position of the buffer, after making it grow if the new position is beyond its limit.
     *
     * @param position the new position
     */
    public void position(int position) {
    	buffer = BufferHandler.ensureRemaining(buffer, position - BufferHandler.position(buffer), initialPosition);
        BufferHandler.position(buffer, position);
    }

    /**
     * Returns the capacity that the buffer had when the stream was created.
     *
     * @return the initial capacity
     */
    public int initialCapacity() {
        return initialCapacity;
    }

    InputStream toBufferedInputStream() {
        return new ByteBufferInputStream(buffer);
    }

	/**
	 * Returns a new buffer that shares the content of the buffer, from its start up to the current position, or up to
	 * its limit if the position is zero.
	 *
	 * @return a buffer with the content written
	 */
	public ByteBuffer toByteBuffer() {
		return BufferHandler.shareContent(buffer);
	}

	/**
	 * Returns a copy of the content of the buffer, from its start up to the current position, or up to its limit if the
	 * position is zero.
	 *
	 * @return the content written
	 */
	public byte[] toByteArray() {
		return BufferHandler.toByteArray(toByteBuffer());
	}

    /**
     * Releases the buffer: after this method the stream can no longer be used.
     */
    @Override
    public void close() {
    	this.initialCapacity = null;
		this.initialPosition = null;
		this.buffer = null;
    }
}