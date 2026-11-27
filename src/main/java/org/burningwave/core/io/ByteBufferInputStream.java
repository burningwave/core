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

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

/**
 * An input stream that reads the content of a {@link ByteBuffer}, without changing the position of the buffer: if its
 * position is greater than zero, the stream reads the bytes from the start up to the position, as after the buffer has
 * been written, otherwise it reads the bytes from the start up to the limit.
 */
public final class ByteBufferInputStream extends InputStream {
    private ByteBuffer buffer;
    private ByteBuffer bufferCopy;

    /**
     * Creates a stream that reads the content of a buffer.
     *
     * @param buffer the buffer, whose content is shared, not copied
     */
    public ByteBufferInputStream(ByteBuffer buffer) {
        this.buffer = BufferHandler.shareContent(buffer);
        this.bufferCopy = BufferHandler.shareContent(buffer);
    }

    /**
     * Returns the buffer from which the stream reads: its position is the number of bytes already read.
     *
     * @return the buffer from which the stream reads
     */
    public ByteBuffer getBuffer() {
    	return buffer;
    }

    /**
     * Returns a new buffer that shares the whole content read by this stream, from its start, whatever the number of
     * bytes already read.
     *
     * @return a buffer with the whole content
     */
    public ByteBuffer toByteBuffer() {
		return BufferHandler.duplicate(bufferCopy);
	}

    /**
     * Restarts the reading from the start of the content. Marks are not supported: this method does not need one.
     *
     * @throws IOException never, even though it is declared
     */
    @Override
    public synchronized void reset() throws IOException {
    	buffer = BufferHandler.duplicate(toByteBuffer());
    }

    @Override
	public int read() {
        if (!buffer.hasRemaining()) {
            return -1;
        }
        return buffer.get() & 0xFF;
    }

    @Override
	public int read(byte[] bytes, int off, int len) {
        if (!buffer.hasRemaining()) {
            return -1;
        }

        len = Math.min(len, buffer.remaining());
        buffer.get(bytes, off, len);
        return len;
    }

    /**
     * Releases the buffers: after this method the stream can no longer be read.
     *
     * @throws IOException never, even though it is declared
     */
    @Override
    public void close() throws IOException {
    	this.buffer = null;
    	this.bufferCopy = null;
    }
}
