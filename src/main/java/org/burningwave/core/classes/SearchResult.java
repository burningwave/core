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




import java.lang.reflect.Member;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.burningwave.core.Closeable;
import org.burningwave.core.Criteria;
import org.burningwave.core.concurrent.QueuedTaskExecutor;


/**
 * The result of a search of a hunter, which holds the items found. It keeps the resources used by the search, such as
 * its registration to the path scanner class loader that loaded the classes, so it must be closed when it is no longer
 * needed.
 *
 * @param <E> the type of the items found
 */
public class SearchResult<E> implements Closeable {
	SearchContext<E> context;
	ClassPathScanner.Abst<E, ?, ?> classPathScanner;

	SearchResult(SearchContext<E> context) {
		this.context = context;
	}

	void setClassPathScanner(ClassPathScanner.Abst<E, ?, ?> classPathScanner) {
		this.classPathScanner = classPathScanner;
		classPathScanner.register(this);
	}

	Collection<E> getItemsFound() {
		return context.getItemsFound();
	}

	Map<String, E> getItemsFoundFlatMap() {
		return context.getItemsFoundFlatMap();
	}


	<C extends CriteriaWithClassElementsSupplyingSupport<E, C, T>, T extends Criteria.TestContext<E, C>> C createCriteriaCopy(C criteria) {
		C criteriaCopy = criteria.createCopy().init(
			context.getSearchConfig().getClassCriteria().getClassSupplier(),
			context.getSearchConfig().getClassCriteria().getByteCodeSupplier()
		);
		Optional.ofNullable(context.getSearchConfig().getClassCriteria().getClassesToBeUploaded()).ifPresent(classesToBeUploaded -> criteriaCopy.useClasses(classesToBeUploaded));
		return criteriaCopy;
	}

	<M extends Member, C extends MemberCriteria<M, C, T>, T extends Criteria.TestContext<M, C>> C createCriteriaCopy(C criteria) {
		C criteriaCopy = criteria.createCopy().init(
			context.getSearchConfig().getClassCriteria().getClassSupplier(),
			context.getSearchConfig().getClassCriteria().getByteCodeSupplier()
		);
		Optional.ofNullable(context.getSearchConfig().getClassCriteria().getClassesToBeUploaded()).ifPresent(classesToBeUploaded -> criteriaCopy.useClasses(classesToBeUploaded));
		return criteriaCopy;
	}

	@SuppressWarnings("unchecked")
	<C extends ClassLoader> C getUsedClassLoader() {
		return (C) context.pathScannerClassLoader;
	}

	/**
	 * Returns the items found that match a criteria, with the same keys of the flat map of the result, that is the
	 * absolute paths of the class files for the class hunter. The test uses a copy of the criteria that supplies the
	 * classes through the class loader of the search, so the criteria can refer to the classes passed to
	 * {@link CriteriaWithClassElementsSupplyingSupport#useClasses(Class...)}.
	 *
	 * @param <C> the type of the criteria
	 * @param <T> the type of the test context of the criteria
	 * @param criteria the criteria
	 * @return the items found that match the criteria
	 */
	public <C extends CriteriaWithClassElementsSupplyingSupport<E, C, T>, T extends CriteriaWithClassElementsSupplyingSupport.TestContext<E, C>> Map<String, E> getClasses(C criteria) {
		try (C criteriaCopy = createCriteriaCopy(criteria)) {
			Map<String, E> itemsFound = new HashMap<>();
			getItemsFoundFlatMap().forEach((path, javaClass) -> {
				if (criteriaCopy.testWithFalseResultForNullEntityOrTrueResultForNullPredicate(javaClass).getResult()) {
					itemsFound.put(path, javaClass);
				}
			});
			return itemsFound;
		}
	}

	/**
	 * Returns the only item found that matches a criteria, as
	 * {@link #getClasses(CriteriaWithClassElementsSupplyingSupport)} does. If more than one item matches, this method
	 * throws an {@link Exception}, even though it does not declare it.
	 *
	 * @param <C> the type of the criteria
	 * @param <T> the type of the test context of the criteria
	 * @param criteria the criteria
	 * @return the key and the item that match the criteria, or {@code null} if no item matches
	 */
	public <C extends CriteriaWithClassElementsSupplyingSupport<E, C, T>, T extends Criteria.TestContext<E, C>> Map.Entry<String, E> getUnique(C criteria) {
		Map<String, E> itemsFound = getClasses(criteria);
		if (itemsFound.size() > 1) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("Found more than one element");
		}
		return itemsFound.entrySet().stream().findFirst().orElseGet(() -> null);
	}


	/**
	 * Waits for the end of the search, when it runs in a background task because the search configuration sets
	 * {@link SearchConfig#waitForSearchEnding(boolean) waitForSearchEnding(false)}; otherwise it returns immediately.
	 */
	public void waitForSearchEnding() {
		context.waitForSearchEnding();
	}

	/**
	 * Returns the names of the classes skipped by the search because they could not be loaded, since a class that they
	 * need is missing, together with the names of the missing classes.
	 *
	 * @return the names of the skipped and of the missing classes
	 */
	public Collection<String> getSkippedClassNames() {
		return context.getSkippedClassNames();
	}

	/**
	 * Returns the background task of the search.
	 *
	 * @return the task of the search, or {@code null} if the search ran in the calling thread
	 */
	public QueuedTaskExecutor.Task getSearchTask() {
		return context.getSearchTask();
	}

	/**
	 * Sets whether closing this result also closes the default path scanner class loader of the hunter, if this result
	 * is its last client: it is {@code true} by default.
	 *
	 * @param flag {@code true} to close the default path scanner class loader when this result is closed and nothing
	 * else uses it
	 */
	public void setRequestToClosePathScannerClassLoaderOnClose(boolean flag) {
		context.setrequestToClosePathScannderClassLoaderOnClose(flag);
	}

	/**
	 * Closes this result and unregisters it from the path scanner class loaders of the search, which are closed if they
	 * have no other clients: see {@link #setRequestToClosePathScannerClassLoaderOnClose(boolean)}.
	 */
	@Override
	public void close() {
		context.close();
		context = null;
		classPathScanner.unregister(this);
		classPathScanner = null;
	}
}