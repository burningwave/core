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

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Function;

import org.burningwave.core.Criteria;

/**
 * A criteria whose conditions can use classes loaded through the class loader that loads the tested elements: the
 * classes passed to {@link #useClasses(Class...)} are loaded again through that class loader and supplied to the
 * conditions that receive them, so that they can be compared with the tested elements even when these are loaded by an
 * isolated class loader. It is the base class of {@link ClassCriteria} and of the member criteria.
 *
 * @param <E> the type of the elements tested
 * @param <C> the type of the criteria
 * @param <T> the type of the test context
 */
@SuppressWarnings("unchecked")
public abstract class CriteriaWithClassElementsSupplyingSupport<
	E,
	C extends CriteriaWithClassElementsSupplyingSupport<E, C, T>,
	T extends Criteria.TestContext<E, C>
> extends Criteria<E, C, T>  {
	Map<Class<?>[], List<Class<?>>> uploadedClassesMap;
	List<Class<?>> classesToBeUploaded;
	Map<Class<?>, Class<?>> uploadedClasses;
	Function<Class<?>, Class<?>> classSupplier;

	Map<Class<?>[], List<ByteBuffer>> byteCodeForClasses;
	Map<Class<?>, byte[]> loadedBytecode;
	Function<Class<?>, ByteBuffer> byteCodeSupplier;

	CriteriaWithClassElementsSupplyingSupport() {
		byteCodeForClasses = new ConcurrentHashMap<>();
	}

	C init(Function<Class<?>, Class<?>> classSupplier, Function<Class<?>, ByteBuffer> byteCodeSupplier) {
		if (classSupplier != null) {
			this.classSupplier = classSupplier;
			this.uploadedClassesMap = new HashMap<>();
		}
		if (byteCodeSupplier != null) {
			this.byteCodeSupplier = byteCodeSupplier;
			this.byteCodeForClasses = new HashMap<>();
		}
		return (C)this;
	}

	@Override
	protected C logicOperation(C leftCriteria, C rightCriteria,
		Function<BiPredicate<T, E>, Function<BiPredicate<? super T, ? super E>, BiPredicate<T, E>>> binaryOperator,
		C targetCriteria
	) {
		C newCriteria = super.logicOperation(leftCriteria, rightCriteria, binaryOperator, targetCriteria);
		if (leftCriteria.classesToBeUploaded != null) {
			newCriteria.useClasses(leftCriteria.classesToBeUploaded);
		}
		if (rightCriteria.classesToBeUploaded != null) {
			newCriteria.useClasses(rightCriteria.classesToBeUploaded);
		}
		return newCriteria;
	}

	Function<Class<?>, Class<?>> getClassSupplier() {
		return classSupplier;
	}

	Function<Class<?>, ByteBuffer> getByteCodeSupplier() {
		return byteCodeSupplier;
	}

	Class<?> retrieveClass(Class<?> cls) {
		if (classSupplier != null) {
			return classSupplier.apply(cls);
		}
		return cls;
	}

	Map<Class<?>, Class<?>> getUploadedClasses() {
		if (uploadedClasses == null) {
			synchronized (this) {
				if (uploadedClasses == null) {
					Map<Class<?>, Class<?>> uploadedClasses = new HashMap<>();
					for (Class<?> cls : classesToBeUploaded) {
						uploadedClasses.put(cls, classSupplier.apply(cls));
					}
					this.uploadedClasses = uploadedClasses;
				}
			}
		}
		return uploadedClasses;
	}

	List<Class<?>> getClassesToBeUploaded() {
		return classesToBeUploaded;
	}

	/**
	 * Adds classes that the conditions of this criteria use: when the criteria is used in a search, they are loaded
	 * through the class loader of the search and supplied to the conditions that receive them, such as
	 * {@link ClassCriteria#byClassesThatMatch(java.util.function.BiPredicate)}.
	 *
	 * @param classes the classes
	 * @return this criteria
	 */
	public C useClasses(Class<?>... classes) {
		if (classesToBeUploaded == null) {
			classesToBeUploaded = new CopyOnWriteArrayList<>();
		}
		for (Class<?> cls : classes) {
			classesToBeUploaded.add(cls);
		}
		return (C)this;
	}


	/**
	 * Adds classes that the conditions of this criteria use: see {@link #useClasses(Class...)}.
	 *
	 * @param classes the classes
	 * @return this criteria
	 */
	public C useClasses(Collection<Class<?>> classes) {
		if (classesToBeUploaded == null) {
			classesToBeUploaded = new CopyOnWriteArrayList<>();
		}
		classesToBeUploaded.addAll(classes);
		return (C)this;
	}

	List<Class<?>> retrieveUploadedClasses(Class<?>... classes) {
		List<Class<?>> uploadedClasses = uploadedClassesMap.get(classes);
		if (uploadedClasses == null) {
			synchronized(uploadedClassesMap) {
				if ((uploadedClasses = uploadedClassesMap.get(classes)) == null) {
					uploadedClasses = new CopyOnWriteArrayList<>();
					for (Class<?> element : classes) {
						uploadedClasses.add(element.isPrimitive()? element :classSupplier.apply(element));
					}
					uploadedClassesMap.put(
						classes, uploadedClasses
					);
				}
			}
		}
		return uploadedClasses;
	}

	Map<Class<?>, byte[]> getLoadedBytecode() {
		if (loadedBytecode == null) {
			synchronized (this) {
				Map<Class<?>, byte[]> loadedBytecode = new HashMap<>();
				for (Class<?> cls : classesToBeUploaded) {
					loadedBytecode.put(cls, BufferHandler.toByteArray(byteCodeSupplier.apply(cls)));
				}
				this.loadedBytecode = loadedBytecode;
			}
		}
		return loadedBytecode;
	}

	List<ByteBuffer> retrieveByteCode(C criteria, Class<?>[] classes) {
		List<ByteBuffer> byteCode = criteria.byteCodeForClasses.get(classes);
		if (byteCode == null) {
			synchronized (criteria.byteCodeForClasses) {
				byteCode = criteria.byteCodeForClasses.get(classes);
				if (byteCode == null) {
					byteCode = new CopyOnWriteArrayList<>();
					for (Class<?> cls : classes) {
						byteCode.add(byteCodeSupplier.apply(cls));
					}
					criteria.byteCodeForClasses.put(classes, byteCode);
				}
			}
		}
		return byteCode;
	}

	@Override
	public C createCopy() {
		C copy = super.createCopy();
		if (this.classesToBeUploaded != null) {
			copy.useClasses(this.classesToBeUploaded);
		}
		return copy;
	}

	/**
	 * Releases the resources of this criteria, such as the classes and the byte code that it has loaded.
	 */
	@Override
	public void close() {
		if (uploadedClassesMap != null) {
			uploadedClassesMap.clear();
		}
		uploadedClassesMap = null;
		if (classesToBeUploaded != null) {
			classesToBeUploaded.clear();
		}
		classesToBeUploaded = null;
		if (byteCodeForClasses != null) {
			byteCodeForClasses.clear();
		}
		byteCodeForClasses = null;
		if (loadedBytecode != null) {
			loadedBytecode.clear();
		}
		loadedBytecode = null;
		classSupplier = null;
		byteCodeSupplier = null;
		super.close();
	}
}
