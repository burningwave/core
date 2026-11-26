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

import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;

import java.lang.reflect.Member;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.burningwave.core.Criteria;
import org.burningwave.core.assembler.ComponentSupplier;
import org.burningwave.core.io.PathHelper;


/**
 * A hunter that searches the class paths, and the other paths set in a {@link SearchConfig}, for the classes that match
 * a {@link ClassCriteria}, and loads them through a {@link PathScannerClassLoader}. The criteria can also select the
 * classes by their members, which the search result then returns:
 * <pre>{@code
 * MethodCriteria methodCriteria = MethodCriteria.forEntireClassHierarchy().name("execute"::equals);
 * try (ClassHunter.SearchResult result = componentSupplier.getClassHunter().findBy(
 *     SearchConfig.forResources("org/example").by(ClassCriteria.create().byMembers(methodCriteria))
 * )) {
 *     Collection<Class<?>> classes = result.getClasses();
 *     Collection<Member> methods = result.getMembersBy(methodCriteria);
 * }
 * }</pre>
 * The class hunter is supplied by {@link org.burningwave.core.assembler.ComponentSupplier#getClassHunter()}.
 */
@SuppressWarnings("unchecked")
public interface ClassHunter extends ClassPathScanner<Class<?>, ClassHunter.SearchResult> {

	/**
	 * The configuration of the class hunter.
	 */
	public static abstract class Configuration {

		/**
		 * The keys of the configuration properties of the class hunter.
		 */
		public static abstract class Key {
			/**
			 * The prefix of the keys of the configuration properties of the class hunter.
			 */
			public final static String NAME_IN_CONFIG_PROPERTIES = "class-hunter";
			/**
			 * The key of the property that sets the default path scanner class loader of the class hunter, which loads
			 * the classes found: its value can be a function that receives the component supplier and returns the class
			 * loader, or the source code that returns it. By default it is the {@link PathScannerClassLoader} of the
			 * component container.
			 */
			public final static String DEFAULT_PATH_SCANNER_CLASS_LOADER = NAME_IN_CONFIG_PROPERTIES + ".default-path-scanner-class-loader";
			/**
			 * The key of the property that sets how the class hunter recognizes the class files when the search
			 * configuration has no file filter, by default the value of the
			 * {@link ClassPathScanner.Configuration.Key#DEFAULT_CHECK_FILE_OPTIONS} property.
			 */
			public final static String PATH_SCANNER_CLASS_LOADER_SEARCH_CONFIG_CHECK_FILE_OPTIONS = NAME_IN_CONFIG_PROPERTIES + ".new-isolated-path-scanner-class-loader.search-config.check-file-option";

		}

		/**
		 * The default values of the configuration properties of the class hunter.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_IMPORTS_SUFFIX,
				"${"+ CodeExecutor.Configuration.Key.COMMON_IMPORTS + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${"+ Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER + "." + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_KEY +".additional-imports}" + IterableObjectHelper.getDefaultValuesSeparator() +
				PathScannerClassLoader.class.getName() + IterableObjectHelper.getDefaultValuesSeparator()
			);
			defaultValues.put(Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_NAME_SUFFIX, ClassHunter.class.getPackage().getName() + ".DefaultPathScannerClassLoaderRetrieverForClassHunter");
			//DEFAULT_VALUES.put(Key.PARENT_CLASS_LOADER_FOR_PATH_SCANNER_CLASS_LOADER, "Thread.currentThread().getContextClassLoader()");
			defaultValues.put(
				Key.DEFAULT_PATH_SCANNER_CLASS_LOADER,
				(Function<ComponentSupplier, ClassLoader>)(componentSupplier) ->
					componentSupplier.getPathScannerClassLoader()
			);
			defaultValues.put(
				Key.PATH_SCANNER_CLASS_LOADER_SEARCH_CONFIG_CHECK_FILE_OPTIONS,
				"${" + ClassPathScanner.Configuration.Key.DEFAULT_CHECK_FILE_OPTIONS + "}"
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}
	}

	/**
	 * Creates a class hunter. Usually it is not called directly: the class hunter is supplied by
	 * {@link org.burningwave.core.assembler.ComponentSupplier#getClassHunter()}.
	 *
	 * @param pathHelper the path helper used to resolve the paths to scan
	 * @param defaultPathScannerClassLoaderOrDefaultClassLoaderSupplier the default path scanner class loader, or a
	 * supplier of it
	 * @param config the configuration of the class hunter
	 * @return the new class hunter
	 */
	public static ClassHunter create(
		PathHelper pathHelper,
		Object defaultPathScannerClassLoaderOrDefaultClassLoaderSupplier,
		Map<?, ?> config
	) {
		return new ClassHunterImpl(
			pathHelper, defaultPathScannerClassLoaderOrDefaultClassLoaderSupplier, config
		);
	}

	/**
	 * The result of a search of the class hunter: the classes found and, if the {@link ClassCriteria} selects the
	 * classes through {@link ClassCriteria#byMembers(MemberCriteria)}, the members found in them. It must be closed
	 * when it is no longer needed.
	 */
	public static class SearchResult extends org.burningwave.core.classes.SearchResult<Class<?>> {
		SearchResult(ClassHunterImpl.SearchContext context) {
			super(context);
		}

		/**
		 * Returns the members found in the classes through the member criteria of the {@link ClassCriteria}, grouped by
		 * class and by member criteria.
		 *
		 * @return the members found for each class and member criteria
		 */
		public Map<Class<?>, Map<MemberCriteria<?, ?, ?>, Collection<Member>>> getMembers() {
			return ((ClassHunterImpl.SearchContext)this.context).getMembersFound();
		}

		/**
		 * Returns the members found through the member criteria of the {@link ClassCriteria}, grouped by member
		 * criteria.
		 *
		 * @return the members found for each member criteria
		 */
		public Map<MemberCriteria<?, ?, ?>, Collection<Member>> getMembersFlatMap() {
			return ((ClassHunterImpl.SearchContext)this.context).getMembersFoundFlatMap();
		}

		/**
		 * Returns the classes found.
		 *
		 * @return the classes found
		 */
		public Collection<Class<?>> getClasses() {
			return context.getItemsFound();
		}

		/**
		 * Returns the classes found, mapped by the absolute path of their class file.
		 *
		 * @return the classes found, mapped by the absolute path of their class file
		 */
		public Map<String, Class<?>> getClassesFlatMap() {
			return context.getItemsFoundFlatMap();
		}

		/**
		 * Returns the members found through a member criteria: if it is one of the criteria used in the search, the
		 * members found through it; otherwise, the members found through the criteria of the search that also match it.
		 *
		 * @param <M> the type of the members
		 * @param <C> the type of the member criteria
		 * @param <T> the type of the test context of the criteria
		 * @param criteria the member criteria
		 * @return the members found
		 */
		public <M extends Member, C extends MemberCriteria<M, C, T>, T extends Criteria.TestContext<M, C>> Collection<Member> getMembersBy(C criteria) {
			Collection<Member> membersFoundByCriteria = getMembersFlatMap().get(criteria);
			if (membersFoundByCriteria != null && membersFoundByCriteria.size() > 0) {
				return membersFoundByCriteria;
			} else {
				try (C criteriaCopy = createCriteriaCopy(criteria)) {
					final Collection<Member> membersFoundByCriteriaFinal = new HashSet<>();
					((ClassHunterImpl.SearchContext)this.context).getMembersFoundFlatMap().values().forEach((membersCollection) -> {
						membersCollection.stream().filter(
							(member) ->
								criteriaCopy.testWithFalseResultForNullEntityOrTrueResultForNullPredicate((M)member).getResult()
						).collect(
							Collectors.toCollection(() -> membersFoundByCriteriaFinal)
						);
					});
					return membersFoundByCriteriaFinal;
				}
			}
		}
	}
}