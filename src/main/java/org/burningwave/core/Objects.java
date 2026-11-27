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
package org.burningwave.core;

import static org.burningwave.core.assembler.StaticComponentContainer.Driver;

import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.io.Serializable;
import java.util.UUID;

import org.burningwave.core.io.FileOutputStream;
import org.burningwave.core.io.FileSystemItem;

/**
 * Utility methods for objects, such as identifiers, conversions of values and serialization. The component is supplied
 * by {@link org.burningwave.core.assembler.StaticComponentContainer#Objects}.
 */
@SuppressWarnings("unchecked")
public class Objects {

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Objects}.
	 *
	 * @return the new component
	 */
	public static Objects create() {
		return new Objects();
	}

	/**
	 * Returns the id of an object, as {@link #getId(Object)} does, or a random UUID if the object is {@code null}.
	 *
	 * @param target the object
	 * @return the id of the object, or a random UUID
	 */
	public String getIdOrUUIDIfNull(Object target) {
		try {
			return target.getClass().getName() + "@" +  System.identityHashCode(target);
		} catch (NullPointerException exc) {
			if (target != null) {
				throw exc;
			}
			return UUID.randomUUID().toString();
		}
	}

	/**
	 * Returns the id of an object: the name of its class followed by {@code @} and its identity hash code.
	 *
	 * @param target the object
	 * @return the id of the object
	 */
	public String getId(Object target) {
		return target.getClass().getName() + "@" +  System.identityHashCode(target);

	}

	/**
	 * Returns the id of an object as {@link Object#toString()} builds it by default: the name of its class followed by
	 * {@code @} and its identity hash code in hexadecimal.
	 *
	 * @param target the object
	 * @return the id of the object
	 */
	public String getStandardId(Object target) {
		return target.getClass().getName() + "@" +  Integer.toHexString(System.identityHashCode(target));
	}

	/**
	 * Returns the id of an object, as {@link #getId(Object)} does, followed by an underscore and the current time in
	 * milliseconds.
	 *
	 * @param target the object
	 * @return the id of the object at the current time
	 */
	public String getCurrentId(Object target) {
		return target.getClass().getName() + "@" +  System.identityHashCode(target) + "_" + System.currentTimeMillis();
	}

	/**
	 * Returns an id of a class: its name followed by {@code @} and the identity hash code of {@code Class.class}, so
	 * the classes with the same name loaded by different class loaders have the same id.
	 *
	 * @param targetClass the class
	 * @return the id of the class
	 */
	public String getClassId(Class<?> targetClass) {
		return targetClass.getName() + "@" + System.identityHashCode(targetClass.getClass());
	}

	/**
	 * Converts an object into an {@code int}: an {@link Integer} is unboxed, any other object is parsed from its string
	 * representation.
	 *
	 * @param object the object
	 * @return the {@code int} value
	 * @throws NumberFormatException if the string representation is not an integer
	 */
	public int toInt(Object object) {
		return object instanceof Integer ?
			(int)object
			: Integer.valueOf(
				object.toString()
			);
	}

	/**
	 * Converts an object into a {@code long}: a {@link Long} is unboxed, any other object is parsed from its string
	 * representation.
	 *
	 * @param object the object
	 * @return the {@code long} value
	 * @throws NumberFormatException if the string representation is not an integer
	 */
	public long toLong(Object object) {
		return object instanceof Long ?
			(Long)object
			: Long.valueOf(
				object.toString()
			);
	}

	/**
	 * Converts an object into a {@code boolean}: a {@link Boolean} is unboxed, any other object is {@code true} if its
	 * string representation is {@code true}, ignoring the case.
	 *
	 * @param object the object
	 * @return the {@code boolean} value
	 */
	public boolean toBoolean(Object object) {
		return object instanceof Boolean ?
			(Boolean)object
			: Boolean.valueOf(
				object.toString()
			);
	}

	/**
	 * Serializes an object into a stream, which is then closed: the exceptions are thrown even though they are not
	 * declared.
	 *
	 * @param <S> the type of the object
	 * @param object the object
	 * @param outputStream the stream
	 */
	public <S> void serialize(S object, OutputStream outputStream) {
		try (ObjectOutputStream out = new ObjectOutputStream(outputStream)) {
	        out.writeObject(object);
		} catch (Throwable exc) {
			Driver.throwException(exc);
		}
	}

	/**
	 * Deserializes an object from a stream, which is then closed: the exceptions are thrown even though they are not
	 * declared.
	 *
	 * @param <S> the type of the object
	 * @param inputStream the stream
	 * @return the object
	 */
	public <S extends Serializable> S deserialize(InputStream inputStream) {
		try (ObjectInputStream in = new ObjectInputStream(inputStream)) {
            return (S) in.readObject();
		} catch (Throwable exc) {
			return Driver.throwException(exc);
		}
	}

	/**
	 * Serializes an object into a file: the exceptions are thrown even though they are not declared.
	 *
	 * @param <S> the type of the object
	 * @param object the object
	 * @param absolutePath the absolute path of the file
	 * @return the item of the file
	 */
	public <S extends Serializable> FileSystemItem serializeToPath(S object, String absolutePath) {
		try (FileOutputStream outputStream = FileOutputStream.create(absolutePath)) {
			serialize(object, outputStream);
		} catch (Throwable exc) {
			Driver.throwException(exc);
		}
		return FileSystemItem.ofPath(absolutePath);
	}

	/**
	 * Deserializes an object from a file, also an entry of an archive, as {@link FileSystemItem#toObject()} does.
	 *
	 * @param <S> the type of the object
	 * @param absolutePath the absolute path of the file
	 * @return the object
	 */
	public <S extends Serializable> S deserializeFromPath(String absolutePath) {
		return FileSystemItem.ofPath(absolutePath).toObject();
	}
}
