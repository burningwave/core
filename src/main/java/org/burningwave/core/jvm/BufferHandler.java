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
package org.burningwave.core.jvm;


import static org.burningwave.core.assembler.StaticComponentContainer.Driver;
import static org.burningwave.core.assembler.StaticComponentContainer.Fields;
import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Methods;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import org.burningwave.core.Component;
import org.burningwave.core.io.ByteBufferOutputStream;
import org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig;
import org.burningwave.core.iterable.Properties;
import org.burningwave.core.iterable.Properties.Event;

/**
 * Allocates and handles the byte buffers of the library: the buffers are allocated in the native memory or in the heap,
 * according to the configuration, with a default size. The methods that read and change the position and the limit call
 * the methods of {@link Buffer}, so that the code that uses them also works on Java 8 when it is compiled by a later
 * JDK.
 * <p>
 * The component is supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#BufferHandler} and it is
 * configured through the {@code buffer-handler.default-buffer-size} property, by default 1024 bytes, also in {@code KB}
 * or {@code MB}, as in {@code 1KB}, and the {@code buffer-handler.default-allocation-mode} property, by default
 * {@code ByteBuffer::allocateDirect}, or {@code ByteBuffer::allocate} to allocate the buffers in the heap.
 */
@SuppressWarnings("unchecked")
public class BufferHandler implements Component {

	/**
	 * The configuration of the buffer handler.
	 */
	public static abstract class Configuration {

		/**
		 * The keys of the configuration properties of the buffer handler.
		 */
		public static abstract class Key {

			static final String BUFFER_SIZE = "buffer-handler.default-buffer-size";
			static final String BUFFER_ALLOCATION_MODE = "buffer-handler.default-allocation-mode";

		}

		/**
		 * The default values of the configuration properties of the buffer handler.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(Key.BUFFER_SIZE, "1024");
			defaultValues.put(
				Key.BUFFER_ALLOCATION_MODE,
				"ByteBuffer::allocateDirect"
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}
	}

	Field directAllocatedByteBufferAddressField;
	int defaultBufferSize;
	Function<Integer, ByteBuffer> defaultByteBufferAllocator;
    final static float reallocationFactor = 1.1f;

	/**
	 * Creates a buffer handler configured by properties, whose changes it listens to.
	 *
	 * @param config the configuration properties
	 */
	public BufferHandler(Map<?, ?> config) {
		init(config);
	}

	void init(Map<?, ?> config) {
		setDefaultByteBufferSize(config);
		setDefaultByteBufferAllocationMode(config);
		checkAndListenTo(config);
		Class<?> directByteBufferClass = ByteBuffer.allocateDirect(0).getClass();
		mainCycle:
		while (directByteBufferClass != null && directAllocatedByteBufferAddressField == null) {
			for (Field field : Driver.getDeclaredFields(directByteBufferClass)) {
				if (field.getName().equals("address")) {
					directAllocatedByteBufferAddressField = field;
					break mainCycle;
				}
			}
			directByteBufferClass = directByteBufferClass.getSuperclass();
		}
	}

	private void setDefaultByteBufferSize(Map<?, ?> config) {
		String defaultBufferSize = IterableObjectHelper.resolveStringValue(
			ResolveConfig.forNamedKey(Configuration.Key.BUFFER_SIZE)
			.on(config)
			.withDefaultValues(Configuration.DEFAULT_VALUES)
		);
		try {
			this.defaultBufferSize = Integer.valueOf(defaultBufferSize);
		} catch (Throwable exc) {
			String unit = defaultBufferSize.substring(defaultBufferSize.length()-2);
			String value = defaultBufferSize.substring(0, defaultBufferSize.length()-2);
			if (unit.equalsIgnoreCase("KB")) {
				this.defaultBufferSize = new BigDecimal(value).multiply(new BigDecimal(1024)).intValue();
			} else if (unit.equalsIgnoreCase("MB")) {
				this.defaultBufferSize = new BigDecimal(value).multiply(new BigDecimal(1024 * 1024)).intValue();
			} else {
				this.defaultBufferSize = Integer.valueOf(value);
			}
		}
		ManagedLoggerRepository.logInfo(getClass()::getName, "default buffer size: {} bytes", this.defaultBufferSize);
	}

	private void setDefaultByteBufferAllocationMode(Map<?, ?> config) {
		String defaultByteBufferAllocationMode = IterableObjectHelper.resolveStringValue(
			ResolveConfig.forNamedKey(Configuration.Key.BUFFER_ALLOCATION_MODE)
			.on(config)
			.withDefaultValues(Configuration.DEFAULT_VALUES)
		);
		if (defaultByteBufferAllocationMode.equalsIgnoreCase("ByteBuffer::allocate")) {
			this.defaultByteBufferAllocator = this::allocateInHeap;
			ManagedLoggerRepository.logInfo(getClass()::getName, "default allocation mode: ByteBuffer::allocate");
		} else {
			this.defaultByteBufferAllocator = this::allocateDirect;
			ManagedLoggerRepository.logInfo(getClass()::getName, "default allocation mode: ByteBuffer::allocateDirect");
		}
	}

	/**
	 * Updates the default size of the buffers or the allocation mode when the related property changes.
	 *
	 * @param <K> the type of the keys of the properties
	 * @param <V> the type of the values of the properties
	 * @param config the properties that changed
	 * @param event the kind of change
	 * @param key the key of the property that changed
	 * @param newValue the new value of the property
	 * @param previousValue the previous value of the property
	 */
	@Override
	public <K, V> void processChangeNotification(Properties config, Event event, K key, V newValue, V previousValue) {
		if (event.name().equals(Event.PUT.name())) {
			if (key instanceof String) {
				String keyAsString = (String)key;
				if (keyAsString.equals(Configuration.Key.BUFFER_SIZE)) {
					setDefaultByteBufferSize(config);
				} else if (keyAsString.equals(Configuration.Key.BUFFER_ALLOCATION_MODE)) {
					setDefaultByteBufferAllocationMode(config);
				}
			}
		}
	}

	/**
	 * Returns the default size of the buffers.
	 *
	 * @return the default size, in bytes
	 */
	public int getDefaultBufferSize() {
		return defaultBufferSize;
	}

	/**
	 * Creates a buffer handler. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#BufferHandler}.
	 *
	 * @param config the configuration properties
	 * @return the new buffer handler
	 */
	public static BufferHandler create(Map<?, ?> config) {
		return new BufferHandler(config);
	}

	/**
	 * Allocates a buffer in the configured way: in the native memory or in the heap.
	 *
	 * @param capacity the capacity of the buffer
	 * @return the new buffer
	 */
	public ByteBuffer allocate(int capacity) {
		return defaultByteBufferAllocator.apply(capacity);
	}

	/**
	 * Allocates a buffer in the heap.
	 *
	 * @param capacity the capacity of the buffer
	 * @return the new buffer
	 */
	public ByteBuffer allocateInHeap(int capacity) {
		return ByteBuffer.allocate(capacity);
	}

	/**
	 * Allocates a buffer in the native memory.
	 *
	 * @param capacity the capacity of the buffer
	 * @return the new buffer
	 */
	public ByteBuffer allocateDirect(int capacity) {
		return ByteBuffer.allocateDirect(capacity);
	}

	/**
	 * Returns a buffer that shares the content of another one, with its own position, limit and mark, as
	 * {@link ByteBuffer#duplicate()} does.
	 *
	 * @param buffer the buffer
	 * @return the new buffer
	 */
	public ByteBuffer duplicate(ByteBuffer buffer) {
		return buffer.duplicate();
	}

	/**
	 * Returns the limit of a buffer.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @return the limit
	 */
	public <T extends Buffer> int limit(T buffer) {
		return ((Buffer)buffer).limit();
	}

	/**
	 * Returns the position of a buffer.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @return the position
	 */
	public <T extends Buffer> int position(T buffer) {
		return ((Buffer)buffer).position();
	}

	/**
	 * Sets the limit of a buffer.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @param newLimit the new limit
	 * @return the buffer
	 */
	public <T extends Buffer> T limit(T buffer, int newLimit) {
		return (T)((Buffer)buffer).limit(newLimit);
	}

	/**
	 * Sets the position of a buffer.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @param newPosition the new position
	 * @return the buffer
	 */
	public <T extends Buffer> T position(T buffer, int newPosition) {
		return (T)((Buffer)buffer).position(newPosition);
	}

	/**
	 * Flips a buffer: the limit is set to the position and the position to zero.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @return the buffer
	 */
	public <T extends Buffer> T flip(T buffer) {
		return (T)((Buffer)buffer).flip();
	}

	/**
	 * Returns the capacity of a buffer.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @return the capacity
	 */
	public <T extends Buffer> int capacity(T buffer) {
		return ((Buffer)buffer).capacity();
	}

	/**
	 * Returns the number of elements between the position and the limit of a buffer.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @return the number of remaining elements
	 */
	public <T extends Buffer> int remaining(T buffer) {
		return ((Buffer)buffer).remaining();
	}

	/**
	 * Writes the bytes of an array into a buffer, which is replaced by a bigger one if it does not have enough room, as
	 * {@link #ensureRemaining(ByteBuffer, int)} does.
	 *
	 * @param byteBuffer the buffer
	 * @param heapBuffer the bytes to write
	 * @return the buffer written, which can be a new buffer
	 */
	public ByteBuffer put(ByteBuffer byteBuffer, byte[] heapBuffer) {
		return put(byteBuffer, heapBuffer, heapBuffer.length);
	}

	/**
	 * Writes the first bytes of an array into a buffer, which is replaced by a bigger one if it does not have enough
	 * room, as {@link #ensureRemaining(ByteBuffer, int)} does.
	 *
	 * @param byteBuffer the buffer
	 * @param heapBuffer the array that contains the bytes to write
	 * @param bytesToWrite the number of bytes to write
	 * @return the buffer written, which can be a new buffer
	 */
	public ByteBuffer put(ByteBuffer byteBuffer, byte[] heapBuffer, int bytesToWrite) {
		return put(byteBuffer, heapBuffer, bytesToWrite, 0);
	}

	/**
	 * Returns a buffer that shares the content of another one: if the position of the given buffer is greater than
	 * zero, the new buffer goes from the start up to that position, as after a flip, otherwise it has the same position
	 * and limit.
	 *
	 * @param byteBuffer the buffer
	 * @return the new buffer
	 */
	public ByteBuffer shareContent(ByteBuffer byteBuffer) {
		ByteBuffer duplicated = duplicate(byteBuffer);
		if (position(byteBuffer) > 0) {
			flip(duplicated);
		}
		return duplicated;
	}

	/**
	 * Writes the first bytes of an array into a buffer, which is replaced by a bigger one if it does not have enough
	 * room, as {@link #ensureRemaining(ByteBuffer, int, int)} does.
	 *
	 * @param byteBuffer the buffer
	 * @param heapBuffer the array that contains the bytes to write
	 * @param bytesToWrite the number of bytes to write
	 * @param initialPosition the position to which the replaced buffer is set
	 * @return the buffer written, which can be a new buffer
	 */
	public ByteBuffer put(ByteBuffer byteBuffer, byte[] heapBuffer, int bytesToWrite, int initialPosition) {
		byteBuffer = ensureRemaining(byteBuffer, bytesToWrite, initialPosition);
		byteBuffer.put(heapBuffer, 0, bytesToWrite);
		return byteBuffer;
	}

	/**
	 * Returns a copy of the content of a buffer, as shared by {@link #shareContent(ByteBuffer)}.
	 *
	 * @param byteBuffer the buffer
	 * @return the content
	 */
	public byte[] toByteArray(ByteBuffer byteBuffer) {
    	byteBuffer = shareContent(byteBuffer);
    	byte[] result = new byte[limit(byteBuffer)];
    	byteBuffer.get(result, 0, result.length);
        return result;
	}

    /**
     * Returns the buffer if it has room for a number of bytes, otherwise a bigger buffer with its content, as
     * {@link #expandBuffer(ByteBuffer, int)} does.
     *
     * @param byteBuffer the buffer
     * @param requiredBytes the number of bytes that the buffer must be able to receive
     * @return the buffer, or a new one
     */
    public ByteBuffer ensureRemaining(ByteBuffer byteBuffer, int requiredBytes) {
        return ensureRemaining(byteBuffer, requiredBytes, 0);
    }

    /**
     * Returns the buffer if it has room for a number of bytes, otherwise a bigger buffer with its content, as
     * {@link #expandBuffer(ByteBuffer, int, int)} does.
     *
     * @param byteBuffer the buffer
     * @param requiredBytes the number of bytes that the buffer must be able to receive
     * @param initialPosition the position to which the replaced buffer is set
     * @return the buffer, or a new one
     */
    public ByteBuffer ensureRemaining(ByteBuffer byteBuffer, int requiredBytes, int initialPosition) {
        if (requiredBytes > remaining(byteBuffer)) {
        	return expandBuffer(byteBuffer, requiredBytes, initialPosition);
        }
        return byteBuffer;
    }

	/**
	 * Returns a new buffer, allocated in the configured way, with the content of a buffer up to its position, and with
	 * room for a number of bytes after it: its capacity is the greater between the limit of the buffer increased by ten
	 * percent and the position plus the required bytes. The position of the given buffer is set to zero.
	 *
	 * @param byteBuffer the buffer
	 * @param requiredBytes the number of bytes that the new buffer must be able to receive
	 * @return the new buffer, whose position follows the content copied
	 */
	public ByteBuffer expandBuffer(ByteBuffer byteBuffer, int requiredBytes) {
		return expandBuffer(byteBuffer, requiredBytes, 0);
	}

	/**
	 * Returns a new buffer, allocated in the configured way, with the content of a buffer up to its position, and with
	 * room for a number of bytes after it: its capacity is the greater between the limit of the buffer increased by ten
	 * percent and the position plus the required bytes. The position of the given buffer is set to an initial position.
	 *
	 * @param byteBuffer the buffer
	 * @param requiredBytes the number of bytes that the new buffer must be able to receive
	 * @param initialPosition the position to which the given buffer is set
	 * @return the new buffer, whose position follows the content copied
	 */
	public ByteBuffer expandBuffer(ByteBuffer byteBuffer, int requiredBytes, int initialPosition) {
		int limit = limit(byteBuffer);
		ByteBuffer newBuffer = allocate(Math.max((int)(limit * reallocationFactor), position(byteBuffer) + requiredBytes));
		flip(byteBuffer);
		newBuffer.put(byteBuffer);
        limit(byteBuffer, limit);
        position(byteBuffer, initialPosition);
        return newBuffer;
	}

	private <T extends Buffer> Collection<T> getAllLinkedBuffers(T buffer) {
		Collection<T> allLinkedBuffers = new ArrayList<>();
		allLinkedBuffers.add(buffer);
		while((buffer = Fields.getDirect(buffer, "att")) != null) {
			allLinkedBuffers.add(buffer);
		}
		return allLinkedBuffers;
	}

	/**
	 * Allocates, in the configured way, a buffer with the default size.
	 *
	 * @return the new buffer
	 */
	public ByteBuffer newByteBufferWithDefaultSize() {
		return allocate(defaultBufferSize);
	}

	/**
	 * Allocates a buffer in the configured way.
	 *
	 * @param size the capacity of the buffer, or a negative number for the default size
	 * @return the new buffer
	 */
	public ByteBuffer newByteBuffer(int size) {
		return allocate(size > -1? size : defaultBufferSize);
	}

	/**
	 * Creates a {@link ByteBufferOutputStream} whose buffer has the default size.
	 *
	 * @return the new stream
	 */
	public ByteBufferOutputStream newByteBufferOutputStreamWithDefaultSize() {
		return new ByteBufferOutputStream(defaultBufferSize);
	}

	/**
	 * Creates a {@link ByteBufferOutputStream}.
	 *
	 * @param size the initial capacity of the buffer, or a negative number for the default size
	 * @return the new stream
	 */
	public ByteBufferOutputStream newByteBufferOutputStream(int size) {
		return new ByteBufferOutputStream(size > -1? size : defaultBufferSize);
	}

	/**
	 * Creates a byte array with the default size.
	 *
	 * @return the new array
	 */
	public byte[] newByteArrayWithDefaultSize() {
		return new byte[defaultBufferSize];
	}

	/**
	 * Creates a byte array.
	 *
	 * @param size the size of the array, or a negative number for the default size
	 * @return the new array
	 */
	public byte[] newByteArray(int size) {
		return new byte[size > -1? size : defaultBufferSize];
	}

	/**
	 * Returns the address of the native memory of a direct buffer, read from its internal state.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the direct buffer
	 * @return the address of the native memory
	 * @deprecated it relies on the internal implementation of the direct buffers of the JDK
	 */
	@Deprecated/*(since="12.67.0")*/
	public <T extends Buffer> long getAddress(T buffer) {
		try {
			return (long)Driver.getFieldValue(buffer, directAllocatedByteBufferAddressField);
		} catch (NullPointerException exc) {
			return (long)Driver.getFieldValue(buffer, getDirectAllocatedByteBufferAddressField());
		}
	}

	@Deprecated/*(since="12.67.0")*/
	private Field getDirectAllocatedByteBufferAddressField() {
		if (directAllocatedByteBufferAddressField == null) {
			synchronized (this) {
				if (directAllocatedByteBufferAddressField == null) {
					try {
						this.wait();
					} catch (InterruptedException exc) {
						org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
					}
				}
			}
		}
		return directAllocatedByteBufferAddressField;
	}

	/**
	 * Releases the native memory of a direct buffer through its internal cleaner; a buffer in the heap is left to the
	 * garbage collector.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @param force {@code true} to look for the cleaner also in the buffers to which the buffer is attached
	 * @return {@code true} if the memory has been released, or if the buffer is in the heap
	 * @deprecated it relies on the internal implementation of the direct buffers of the JDK
	 */
	@Deprecated/*(since="12.67.0")*/
	public <T extends Buffer> boolean destroy(T buffer, boolean force) {
		if (buffer.isDirect()) {
			BufferHandler.Cleaner cleaner = getCleaner(buffer, force);
			if (cleaner != null) {
				return cleaner.clean();
			}
			return false;
		} else {
			return true;
		}
	}

	@Deprecated/*(since="12.67.0")*/
	private <T extends Buffer> Object getInternalCleaner(T buffer, boolean findInAttachments) {
		if (buffer.isDirect()) {
			if (buffer != null) {
				Object cleaner;
				if ((cleaner = Fields.get(buffer, "cleaner")) != null) {
					return cleaner;
				} else if (findInAttachments){
					return getInternalCleaner(Fields.getDirect(buffer, "att"), findInAttachments);
				}
			}
		}
		return null;
	}

	@Deprecated/*(since="12.67.0")*/
	private <T extends Buffer> Object getInternalDeallocator(T buffer, boolean findInAttachments) {
		if (buffer.isDirect()) {
			Object cleaner = getInternalCleaner(buffer, findInAttachments);
			if (cleaner != null) {
				return Fields.getDirect(cleaner, "thunk");
			}
		}
		return null;
	}

	/**
	 * Returns an object that releases the native memory of a direct buffer through its internal cleaner.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @param findInAttachments {@code true} to look for the cleaner also in the buffers to which the buffer is attached
	 * @return the cleaner, or {@code null} if the buffer has none
	 * @deprecated it relies on the internal implementation of the direct buffers of the JDK
	 */
	@Deprecated/*(since="12.67.0")*/
	public  <T extends Buffer> BufferHandler.Cleaner getCleaner(T buffer, boolean findInAttachments) {
		Object cleaner;
		if ((cleaner = getInternalCleaner(buffer, findInAttachments)) != null) {
			return new Cleaner () {

				@Override
				public boolean clean() {
					if (getAddress() != 0) {
						Methods.invokeDirect(cleaner, "clean");
						getAllLinkedBuffers(buffer).stream().forEach(linkedBuffer ->
							Fields.setDirect(linkedBuffer, "address", 0L)
						);
						return true;
					}
					return false;
				}

				long getAddress() {
					return Long.valueOf((long)Fields.getDirect(Fields.getDirect(cleaner, "thunk"), "address"));
				}

				@Override
				public boolean cleaningHasBeenPerformed() {
					return getAddress() == 0;
				}

			};
		}
		return null;
	}

	/**
	 * Returns an object that frees the native memory of a direct buffer through the internal deallocator of its
	 * cleaner.
	 *
	 * @param <T> the type of the buffer
	 * @param buffer the buffer
	 * @param findInAttachments {@code true} to look for the cleaner also in the buffers to which the buffer is attached
	 * @return the deallocator, or {@code null} if the buffer is not direct or has no cleaner
	 * @deprecated it relies on the internal implementation of the direct buffers of the JDK
	 */
	@Deprecated/*(since="12.67.0")*/
	public <T extends Buffer> BufferHandler.Deallocator getDeallocator(T buffer, boolean findInAttachments) {
		if (buffer.isDirect()) {
			Object deallocator;
			if ((deallocator = getInternalDeallocator(buffer, findInAttachments)) != null) {
				return new Deallocator() {

					@Override
					public boolean freeMemory() {
						if (getAddress() != 0) {
							synchronized (this) {
								if (getAddress() != 0) {
									Methods.invokeDirect(deallocator, "run");
									getAllLinkedBuffers(buffer).stream().forEach(linkedBuffer ->
										Fields.setDirect(linkedBuffer, "address", 0L)
									);
									//Patch for JDK 22
									if (getAddress() != 0) {
										Fields.setDirect(deallocator, "address", 0L);
									}
									return true;
								}
							}
						}
						return false;
					}

					public long getAddress() {
						return Long.valueOf((long)Fields.getDirect(deallocator, "address"));
					}

					@Override
					public boolean memoryHasBeenReleased() {
						return getAddress() == 0;
					}

				};
			}
		}
		return null;
	}

	/**
	 * Frees the native memory of a direct buffer.
	 *
	 * @deprecated it relies on the internal implementation of the direct buffers of the JDK
	 */
	@Deprecated/*(since="12.67.0")*/
	public static interface Deallocator {

		/**
		 * Frees the native memory of the buffer, if it has not been freed yet.
		 *
		 * @return {@code true} if the memory has been freed by this call
		 */
		public boolean freeMemory();

		/**
		 * Tells whether the native memory of the buffer has been freed.
		 *
		 * @return {@code true} if the memory has been freed
		 */
		boolean memoryHasBeenReleased();

	}

	/**
	 * Releases the native memory of a direct buffer through its internal cleaner.
	 *
	 * @deprecated it relies on the internal implementation of the direct buffers of the JDK
	 */
	@Deprecated/*(since="12.67.0")*/
	public static interface Cleaner {

		/**
		 * Releases the native memory of the buffer, if it has not been released yet.
		 *
		 * @return {@code true} if the memory has been released by this call
		 */
		public boolean clean();

		/**
		 * Tells whether the native memory of the buffer has been released.
		 *
		 * @return {@code true} if the memory has been released
		 */
		public boolean cleaningHasBeenPerformed();

	}

}