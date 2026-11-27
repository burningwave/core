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


import static org.burningwave.core.assembler.StaticComponentContainer.Cache;
import static org.burningwave.core.assembler.StaticComponentContainer.Classes;
import static org.burningwave.core.assembler.StaticComponentContainer.Driver;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import org.burningwave.core.function.Executor;

import io.github.toolfactory.jvm.util.Strings;

/**
 * Finds fields and reads and writes their values, also when they are not accessible. The methods that receive a field
 * name search it in the class of the target object, then in its interfaces and superclasses, and make it accessible;
 * the found fields are cached.
 * <p>
 * The methods without {@code Direct} in their name use the reflection API, making the field accessible if needed; the
 * {@code Direct} methods read and write the values through the JVM driver, which also works on the final fields and
 * when the module system does not allow the reflective access:
 * <pre>{@code
 * String value = Fields.getDirect(object, "privateField");
 * Fields.setDirect(object, "privateField", "new value");
 * Map<Field, ?> allValues = Fields.getAll(object);
 * }</pre>
 * The component is supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#Fields}.
 */
@SuppressWarnings("unchecked")
public class Fields extends Members.Handler<Field, FieldCriteria> {

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Fields}.
	 *
	 * @return the new component
	 */
	public static Fields create() {
		return new Fields();
	}

	/**
	 * Returns the value of a static field through the reflection API.
	 *
	 * @param <T> the type of the value
	 * @param field the static field
	 * @return the value of the field
	 */
	public <T> T getStatic(Field field) {
		return get(null, field);
	}

	/**
	 * Returns the value of a field of an object through the reflection API, making the field accessible if needed.
	 *
	 * @param <T> the type of the value
	 * @param target the object, or {@code null} for a static field
	 * @param field the field
	 * @return the value of the field
	 */
	public <T> T get(Object target, Field field) {
		try {
			return (T)field.get(target);
		} catch (IllegalAccessException exc) {
			setAccessible(field, true);
			return Executor.get(() -> (T)field.get(target));
		}
	}

	/**
	 * Returns the value of a static field, found by name in a class and in its hierarchy, through the reflection API.
	 * If the field does not exist, this method throws a {@link NoSuchFieldException}.
	 *
	 * @param <T> the type of the value
	 * @param targetClass the class
	 * @param fieldName the name of the field
	 * @return the value of the field
	 */
	public <T> T getStatic(Class<?> targetClass, String fieldName) {
		return getStatic(findFirstAndMakeItAccessible(targetClass, fieldName, null));
	}

	/**
	 * Returns the value of a field, found by name in the class of an object and in its hierarchy, through the
	 * reflection API. If the field does not exist, this method throws a {@link NoSuchFieldException}.
	 *
	 * @param <T> the type of the value
	 * @param target the object
	 * @param fieldName the name of the field
	 * @return the value of the field
	 */
	public <T> T get(Object target, String fieldName) {
		return get(target, findFirstAndMakeItAccessible(Classes.retrieveFrom(target), fieldName, null));
	}

	/**
	 * Returns the value of a static field through the JVM driver.
	 *
	 * @param <T> the type of the value
	 * @param field the static field
	 * @return the value of the field
	 */
	public <T> T getStaticDirect(Field field) {
		return getDirect(null, field);
	}

	/**
	 * Returns the value of a field of an object through the JVM driver.
	 *
	 * @param <T> the type of the value
	 * @param target the object, or {@code null} for a static field
	 * @param field the field
	 * @return the value of the field
	 */
	public <T> T getDirect(Object target, Field field) {
		return Executor.get(() -> (T)Driver.getFieldValue(target, field));
	}

	/**
	 * Returns the value of a static field, found by name in a class and in its hierarchy, through the JVM driver. If
	 * the field does not exist, this method throws a {@link NoSuchFieldException}.
	 *
	 * @param <T> the type of the value
	 * @param targetClass the class
	 * @param fieldName the name of the field
	 * @return the value of the field
	 */
	public <T> T getStaticDirect(Class<?> targetClass, String fieldName) {
		return getStaticDirect(findFirstAndMakeItAccessible(targetClass, fieldName, null));
	}

	/**
	 * Returns the value of a field, found by name in the class of an object and in its hierarchy, through the JVM
	 * driver. If the field does not exist, this method throws a {@link NoSuchFieldException}.
	 *
	 * @param <T> the type of the value
	 * @param target the object
	 * @param fieldName the name of the field
	 * @return the value of the field
	 */
	public <T> T getDirect(Object target, String fieldName) {
		return getDirect(target, findFirstAndMakeItAccessible(Classes.retrieveFrom(target), fieldName, null));
	}

	private void set(Class<?> targetClass, Object target, String fieldName, Object value) {
		set(target, findFirstAndMakeItAccessible(targetClass, fieldName, Classes.retrieveFrom(value)), value);
	}

	/**
	 * Sets the value of a field of an object through the reflection API, making the field accessible if needed.
	 *
	 * @param target the object, or {@code null} for a static field
	 * @param field the field
	 * @param value the new value
	 */
	public void set(Object target, Field field, Object value) {
		try {
			field.set(target, value);
		} catch (IllegalAccessException exc) {
			setAccessible(field, true);
			Executor.run(() -> field.set(target, value));
		}

	}

	/**
	 * Sets the value of a static field through the reflection API.
	 *
	 * @param field the static field
	 * @param value the new value
	 */
	public void setStatic(Field field, Object value) {
		set(null, field, value);
	}

	/**
	 * Sets the value of a static field, found by name in a class and in its hierarchy among the fields whose type can
	 * hold the value, through the reflection API. If the field does not exist, this method throws a
	 * {@link NoSuchFieldException}.
	 *
	 * @param targetClass the class
	 * @param fieldName the name of the field
	 * @param value the new value
	 */
	public void setStatic(Class<?> targetClass, String fieldName, Object value) {
		set(targetClass, null, fieldName, value);
	}

	/**
	 * Sets the value of a field, found by name in the class of an object and in its hierarchy among the fields whose
	 * type can hold the value, through the reflection API. If the field does not exist, this method throws a
	 * {@link NoSuchFieldException}.
	 *
	 * @param target the object
	 * @param fieldName the name of the field
	 * @param value the new value
	 */
	public void set(Object target, String fieldName, Object value) {
		set(Classes.retrieveFrom(target), target, fieldName, value);
	}

	/**
	 * Sets the value of a field of an object through the JVM driver, which also works on the final fields.
	 *
	 * @param target the object, or {@code null} for a static field
	 * @param field the field
	 * @param value the new value
	 */
	public void setDirect(Object target, Field field, Object value) {
		Driver.setFieldValue(target, field, value);
	}

	private void setDirect(Class<?> targetClass, Object target, String fieldName, Object value) {
		setDirect(target, findFirstAndMakeItAccessible(targetClass, fieldName, Classes.retrieveFrom(value)), value);
	}

	/**
	 * Sets the value of a static field, found by name in a class and in its hierarchy among the fields whose type can
	 * hold the value, through the JVM driver. If the field does not exist, this method throws a
	 * {@link NoSuchFieldException}.
	 *
	 * @param targetClass the class
	 * @param fieldName the name of the field
	 * @param value the new value
	 */
	public void setStaticDirect(Class<?> targetClass, String fieldName, Object value) {
		setDirect(targetClass, null, fieldName, value);
	}

	/**
	 * Sets the value of a static field through the JVM driver, which also works on the final fields.
	 *
	 * @param field the static field
	 * @param value the new value
	 */
	public void setStaticDirect(Field field, Object value) {
		setDirect(null, field, value);
	}

	/**
	 * Sets the value of a field, found by name in the class of an object and in its hierarchy among the fields whose
	 * type can hold the value, through the JVM driver. If the field does not exist, this method throws a
	 * {@link NoSuchFieldException}.
	 *
	 * @param target the object
	 * @param fieldName the name of the field
	 * @param value the new value
	 */
	public void setDirect(Object target, String fieldName, Object value) {
		setDirect(Classes.retrieveFrom(target), target, fieldName, value);
	}

	/**
	 * Returns the values of all the static fields of a class and of its hierarchy, through the reflection API.
	 *
	 * @param targetClass the class
	 * @return the values, mapped by field
	 */
	public Map<Field, ?> getAllStatic(Class<?> targetClass) {
		return getAll(() -> findAllAndMakeThemAccessible(targetClass), null);
	}

	/**
	 * Returns the values of all the fields of the class of an object and of its hierarchy, static fields included,
	 * through the reflection API.
	 *
	 * @param target the object
	 * @return the values, mapped by field
	 */
	public Map<Field, ?> getAll(Object target) {
		return getAll(() -> findAllAndMakeThemAccessible(Classes.retrieveFrom(target)), target);
	}

	/**
	 * Returns the values of the fields of an object that match a criteria, through the reflection API.
	 *
	 * @param criteria the field criteria
	 * @param target the object
	 * @return the values, mapped by field
	 */
	public Map<Field, ?> getAll(FieldCriteria criteria, Object target) {
		return getAll(() -> findAllAndMakeThemAccessible(criteria, Classes.retrieveFrom(target)), target);
	}


	private Map<Field, Object> getAll(Supplier<Collection<Field>> fieldsSupplier, Object target) {
		Map<Field, Object> fieldValues = new HashMap<>();
		for (Field field : fieldsSupplier.get()) {
			if (target != null) {
				fieldValues.put(
					field,
					Executor.get(
						() ->
							field.get(
								Modifier.isStatic(field.getModifiers()) ? null : target
							)
					)
				);
			} else if (Modifier.isStatic(field.getModifiers())) {
				fieldValues.put(
					field,
					Executor.get(
						() ->
							field.get(null)
					)
				);
			}
		}
		return fieldValues;
	}

	/**
	 * Returns the values of all the fields of a class and of its hierarchy, read through the JVM driver without a
	 * target object: unlike {@link #getAllStatic(Class)}, it does not skip the instance fields.
	 *
	 * @param targetClass the class
	 * @return the values, mapped by field
	 */
	public Map<Field, ?> getAllStaticDirect(Class<?> targetClass) {
		return getAllDirect(() -> findAllAndMakeThemAccessible(targetClass), null);
	}

	/**
	 * Returns the values of all the fields of the class of an object and of its hierarchy, through the JVM driver.
	 *
	 * @param target the object
	 * @return the values, mapped by field
	 */
	public Map<Field, ?> getAllDirect(Object target) {
		return getAllDirect(() -> findAllAndMakeThemAccessible(Classes.retrieveFrom(target)), target);
	}

	/**
	 * Returns the values of the fields of an object that match a criteria, through the JVM driver.
	 *
	 * @param criteria the field criteria
	 * @param target the object
	 * @return the values, mapped by field
	 */
	public Map<Field, ?> getAllDirect(FieldCriteria criteria, Object target) {
		return getAllDirect(() -> findAllAndMakeThemAccessible(criteria, Classes.retrieveFrom(target)), target);
	}

	private Map<Field, ?> getAllDirect(Supplier<Collection<Field>> fieldsSupplier, Object target) {
		Map<Field, ?> fieldValues = new HashMap<>();
		for (Field field : fieldsSupplier.get()) {
			fieldValues.put(
				field,
				Executor.get(() -> Driver.getFieldValue(target, field))
			);
		}
		return fieldValues;
	}

	/**
	 * Returns the only field with a given name in a class and in its hierarchy, made accessible. If there is no such
	 * field, or there is more than one, this method throws a {@link NoSuchFieldException}.
	 *
	 * @param targetClass the class
	 * @param memberName the name of the field
	 * @return the field
	 */
	public Field findOneAndMakeItAccessible(Class<?> targetClass, String memberName) {
		Collection<Field> members = findAllByExactNameAndMakeThemAccessible(targetClass, memberName, null);
		if (members.size() != 1) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(
				new NoSuchFieldException(
					Strings.compile("Field {} not found or found more than one field in {} hierarchy", memberName, targetClass.getName())
				)
			);
		}
		return members.stream().findFirst().get();
	}

	/**
	 * Returns the first field with a given name in a class and in its hierarchy, made accessible. If there is no such
	 * field, this method throws a {@link NoSuchFieldException}.
	 *
	 * @param targetClass the class
	 * @param fieldName the name of the field
	 * @return the field
	 */
	public Field findFirstAndMakeItAccessible(Class<?> targetClass, String fieldName) {
		return findFirstAndMakeItAccessible(targetClass, fieldName, null);
	}

	/**
	 * Returns the first field with a given name, whose type is the given type or a supertype of it, in a class and in
	 * its hierarchy, made accessible. If there is no such field, this method throws a {@link NoSuchFieldException}.
	 *
	 * @param targetClass the class
	 * @param fieldName the name of the field
	 * @param fieldTypeOrSubType the type of a value that the field must be able to hold, or {@code null} for any type
	 * @return the field
	 */
	public Field findFirstAndMakeItAccessible(Class<?> targetClass, String fieldName, Class<?> fieldTypeOrSubType) {
		Collection<Field> members = findAllByExactNameAndMakeThemAccessible(targetClass, fieldName, fieldTypeOrSubType);
		if (members.size() < 1) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(
				new NoSuchFieldException(
					Strings.compile("Field {} not found in {} hierarchy", fieldName, targetClass.getName())
				)
			);
		}
		return members.stream().findFirst().get();
	}

	/**
	 * Returns all the fields with a given name in a class and in its hierarchy, made accessible.
	 *
	 * @param targetClass the class
	 * @param fieldName the name of the fields
	 * @return the fields found
	 */
	public Collection<Field> findAllByExactNameAndMakeThemAccessible(
		Class<?> targetClass,
		String fieldName
	) {
		return findAllByExactNameAndMakeThemAccessible(targetClass, fieldName, null);
	}

	/**
	 * Returns all the fields with a given name, whose type can hold a value of the given type, in a class and in its
	 * hierarchy, made accessible.
	 *
	 * @param targetClass the class
	 * @param fieldName the name of the fields
	 * @param valueType the type of a value that the fields must be able to hold, or {@code null} for any type
	 * @return the fields found
	 */
	public Collection<Field> findAllByExactNameAndMakeThemAccessible(
		Class<?> targetClass,
		String fieldName,
		Class<?> valueType
	) {
		String cacheKey = getCacheKey(targetClass, "equals " + fieldName, valueType);
		ClassLoader targetClassClassLoader = Classes.getClassLoader(targetClass);
		return Cache.uniqueKeyForFields.getOrUploadIfAbsent(
			targetClassClassLoader,
			cacheKey,
			() ->
				findAllAndMakeThemAccessible(
					FieldCriteria.forEntireClassHierarchy().allThoseThatMatch(field -> {
						if (valueType == null) {
							return field.getName().equals(fieldName);
						} else {
							return field.getName().equals(fieldName) && Classes.isAssignableFrom(field.getType(), valueType);
						}
					}), targetClass
				)
		);
	}

	/**
	 * Returns all the fields of a class and of its hierarchy, made accessible.
	 *
	 * @param targetClass the class
	 * @return the fields found
	 */
	public Collection<Field> findAllAndMakeThemAccessible(
		Class<?> targetClass
	) {
		String cacheKey = getCacheKey(targetClass, "all fields", (Class<?>[])null);
		ClassLoader targetClassClassLoader = Classes.getClassLoader(targetClass);
		return Cache.uniqueKeyForFields.getOrUploadIfAbsent(
			targetClassClassLoader,
			cacheKey,
			() ->
				findAllAndMakeThemAccessible(
					FieldCriteria.forEntireClassHierarchy(), targetClass
				)
		);
	}

	/**
	 * The exception thrown when a field cannot be found.
	 */
	public static class NoSuchFieldException extends RuntimeException {

		private static final long serialVersionUID = 3656790511956737635L;

		/**
		 * Creates the exception.
		 *
		 * @param message the message
		 */
		public NoSuchFieldException(String message) {
			super(message);
		}

	}
}
