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
package org.burningwave.core.classes;

import static org.burningwave.core.assembler.StaticComponentContainer.BufferHandler;
import static org.burningwave.core.assembler.StaticComponentContainer.Classes;
import static org.burningwave.core.assembler.StaticComponentContainer.Streams;

import java.nio.ByteBuffer;
import java.util.function.Consumer;

import org.burningwave.core.Closeable;
import org.burningwave.core.function.ThrowingFunction;
import org.burningwave.core.io.FileSystemItem;

/**
 * The byte code of a class, from which the name of the class and of its package are read. The {@link ByteCodeHunter}
 * returns the classes it finds as {@code JavaClass} objects, and the
 * {@link org.burningwave.core.assembler.StaticComponentContainer#ClassLoaders ClassLoaders} component can define
 * classes from them.
 */
public class JavaClass extends io.github.toolfactory.jvm.util.JavaClass implements Closeable {
	private ByteBuffer byteCode;

	/**
	 * Creates a {@code JavaClass} with the byte code of a loaded class, retrieved through the
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Classes Classes} component.
	 *
	 * @param cls the class
	 */
	public JavaClass(Class<?> cls) {
		this(Classes.getByteCode(cls));
	}

	/**
	 * Creates a {@code JavaClass} with byte code.
	 *
	 * @param byteCode the byte code of the class, which is duplicated
	 */
	public JavaClass(ByteBuffer byteCode) {
		super(byteCode);
		setByteCode0(byteCode);
	}

	/**
	 * Creates a {@code JavaClass} with the byte code of a loaded class.
	 *
	 * @param cls the class
	 * @return the new {@code JavaClass}
	 */
	public static JavaClass create(Class<?> cls) {
		return new JavaClass(cls);
	}

	/**
	 * Creates a {@code JavaClass} with byte code.
	 *
	 * @param byteCode the byte code of the class, which is duplicated
	 * @return the new {@code JavaClass}
	 */
	public static JavaClass create(ByteBuffer byteCode) {
		return new JavaClass(byteCode);
	}

	/**
	 * Creates a {@code JavaClass} with byte code, passes it to a consumer and then closes it.
	 *
	 * @param byteCode the byte code of the class
	 * @param javaClassConsumer the consumer
	 */
	public static void use(ByteBuffer byteCode, Consumer<JavaClass> javaClassConsumer) {
		try(JavaClass javaClass = JavaClass.create(byteCode)) {
			javaClassConsumer.accept(javaClass);
		}
	}

	/**
	 * Creates a {@code JavaClass} with byte code, applies a function to it and then closes it.
	 *
	 * @param <T> the type of the result
	 * @param <E> the type of the exception that the function can throw
	 * @param byteCode the byte code of the class
	 * @param javaClassConsumer the function
	 * @return the result of the function
	 * @throws E if the function throws it
	 */
	public static <T, E extends Throwable> T extractByUsing(ByteBuffer byteCode, ThrowingFunction<JavaClass, T, E> javaClassConsumer) throws E {
		try(JavaClass javaClass = JavaClass.create(byteCode)) {
			return javaClassConsumer.apply(javaClass);
		}
	}

	/**
	 * Returns the byte code of this object, without duplicating the buffer.
	 *
	 * @return the byte code
	 */
	protected ByteBuffer getByteCode0() {
		return this.byteCode;
	}

	/**
	 * Sets the byte code of this object, duplicating the buffer.
	 *
	 * @param byteCode the byte code
	 */
	protected void setByteCode0(ByteBuffer byteCode) {
		this.byteCode = BufferHandler.duplicate(byteCode);
	}

	/**
	 * Returns the path of the package of the class, such as {@code org/example/}.
	 *
	 * @return the path of the package, or {@code null} if the class is in the default package
	 */
	public String getPackagePath() {
		return packageName != null? packageName.replace(".", "/") + "/" : null;
	}

	/**
	 * Returns the name of the class file, such as {@code Outer$Inner.class}.
	 *
	 * @return the name of the class file
	 */
	public String getClassFileName() {
		return simpleName.replace(".", "$") + ".class";
	}


	/**
	 * Returns the path of the class file relative to the class path, such as {@code org/example/Outer$Inner.class}.
	 *
	 * @return the path of the class file
	 */
	public String getPath() {
		String packagePath = getPackagePath();
		String classFileName = getClassFileName();
		String path = null;
		if (packagePath != null) {
			path = packagePath;
		}
		if (classFileName != null) {
			if (path == null) {
				path = "";
			}
			path += classFileName;
		}
		return path;
	}

	/**
	 * Returns the byte code of the class, as a duplicate of the buffer, which shares its content but has its own
	 * position and limit.
	 *
	 * @return the byte code
	 */
	public ByteBuffer getByteCode() {
		return BufferHandler.duplicate(getByteCode0());
	}

	/**
	 * Returns a copy of the byte code of the class.
	 *
	 * @return the byte code, as a byte array
	 */
	public byte[] toByteArray() {
		return BufferHandler.toByteArray(getByteCode());
	}

	/**
	 * Writes the class file into a class path folder, in the folder of its package.
	 *
	 * @param classPathFolder the absolute path of the class path folder
	 * @return the class file written
	 */
	public FileSystemItem storeToClassPath(String classPathFolder) {
		return Streams.store(classPathFolder + "/" + getPath(), getByteCode());
	}

	/**
	 * Creates a new {@code JavaClass} with the same byte code.
	 *
	 * @return the new {@code JavaClass}
	 */
	public JavaClass duplicate() {
		return new JavaClass(getByteCode0());
	}

	/**
	 * Returns the name of the class.
	 *
	 * @return the name of the class
	 */
	@Override
	public String toString() {
		return getName();
	}

	/**
	 * A criteria on {@code JavaClass} objects.
	 */
	protected static class Criteria extends org.burningwave.core.Criteria<JavaClass, Criteria, org.burningwave.core.Criteria.TestContext<JavaClass, Criteria>>{

		/**
		 * Creates a criteria without conditions.
		 *
		 * @return the new criteria
		 */
		public static Criteria create() {
			return new Criteria();
		}

	}

	/**
	 * Releases the byte code held by this object.
	 */
	@Override
	public void close() {
		byteCode = null;
	}
}