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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Optional;

/**
 * The generator of a block of code, such as the body of a method, made of code and of other source generators between
 * two delimiters. It also lists types to import, and it is the code that the {@link CodeExecutor} executes:
 * <pre>{@code
 * BodySourceGenerator body = BodySourceGenerator.createSimple()
 *     .useType(ArrayList.class)
 *     .addCodeLine("List<String> list = new ArrayList<>();")
 *     .addCodeLine("return list;");
 * }</pre>
 */
@SuppressWarnings("unchecked")
public class BodySourceGenerator extends SourceGenerator.Abst {

	private static final long serialVersionUID = 5923611245424078711L;

	private Collection<TypeDeclarationSourceGenerator> usedTypes;
	private String startingDelimiter;
	private String endingDelimiter;
	private String elementPrefix;
	private String elementSeparator;
	private Collection<SourceGenerator> bodyGenerators;

	BodySourceGenerator() {}

	/**
	 * Creates a block between braces, with indented elements.
	 *
	 * @return the new generator
	 */
	public static BodySourceGenerator create() {
		return new BodySourceGenerator().setDelimiters("{\n", "\n}").setElementPrefix("\t");
	}

	/**
	 * Creates a block without delimiters and without indentation.
	 *
	 * @return the new generator
	 */
	public static BodySourceGenerator createSimple() {
		return new BodySourceGenerator().setDelimiters(null, null).setElementPrefix(null);
	}

	/**
	 * Sets the separator of the elements of the block, a space by default.
	 *
	 * @param elementSeparator the separator
	 * @return this generator
	 */
	public BodySourceGenerator setBodyElementSeparator(String elementSeparator) {
		this.elementSeparator = elementSeparator;
		return this;
	}

	/**
	 * Sets the prefix of each line of the block, such as an indentation.
	 *
	 * @param elementPrefix the prefix, or {@code null} for none
	 * @return this generator
	 */
	public BodySourceGenerator setElementPrefix(String elementPrefix) {
		this.elementPrefix = elementPrefix;
		return this;
	}

	/**
	 * Sets the delimiters of the block, such as an opening and a closing brace.
	 *
	 * @param startingDelimiter the starting delimiter, or {@code null} for none
	 * @param endingDelimiter the ending delimiter, or {@code null} for none
	 * @return this generator
	 */
	public BodySourceGenerator setDelimiters(String startingDelimiter, String endingDelimiter) {
		this.startingDelimiter = startingDelimiter;
		this.endingDelimiter = endingDelimiter;
		return this;
	}

	/**
	 * Sets the starting delimiter of the block.
	 *
	 * @param startingDelimiter the starting delimiter, or {@code null} for none
	 * @return this generator
	 */
	public BodySourceGenerator setStartingDelimiter(String startingDelimiter) {
		this.startingDelimiter = startingDelimiter;
		return this;
	}

	/**
	 * Sets the ending delimiter of the block.
	 *
	 * @param endingDelimiter the ending delimiter, or {@code null} for none
	 * @return this generator
	 */
	public BodySourceGenerator setEndingDelimiter(String endingDelimiter) {
		this.endingDelimiter = endingDelimiter;
		return this;
	}

	/**
	 * Adds the code made by source generators.
	 *
	 * @param generators the source generators
	 * @return this generator
	 */
	public BodySourceGenerator addElement(SourceGenerator... generators) {
		Optional.ofNullable(this.bodyGenerators).orElseGet(() -> this.bodyGenerators = new ArrayList<>());
		for (SourceGenerator generator : generators) {
			this.bodyGenerators.add(generator);
		}
		return this;
	}

	/**
	 * Adds code on the current line, without starting a new one.
	 *
	 * @param elements the code
	 * @return this generator
	 */
	public BodySourceGenerator addCode(String... elements) {
		Optional.ofNullable(this.bodyGenerators).orElseGet(() -> this.bodyGenerators = new ArrayList<>());
		for (String element : elements) {
			this.bodyGenerators.add(new SourceGenerator() {

				private static final long serialVersionUID = 5843006583153055991L;

				@Override
				public String make() {
					return element;
				}
			});
		}
		return this;
	}

	boolean isEmpty() {
		return bodyGenerators == null || bodyGenerators.isEmpty();
	}

	/**
	 * Adds lines of code: each of them starts a new line, unless the block is empty.
	 *
	 * @param codes the lines of code
	 * @return this generator
	 */
	public BodySourceGenerator addCodeLine(String... codes) {
		if (codes.length > 0) {
			for (String code : codes) {
				addCode((bodyGenerators != null && !bodyGenerators.isEmpty()? "\n" : "") + code);
			}
		} else {
			addCode((bodyGenerators != null && !bodyGenerators.isEmpty()? "\n" : ""));
		}
		return this;
	}

	/**
	 * Adds the code made by the source generators in a collection.
	 *
	 * @param generators the source generators
	 * @return this generator
	 */
	public BodySourceGenerator addAllElements(Collection<? extends SourceGenerator> generators) {
		Optional.ofNullable(this.bodyGenerators).orElseGet(() -> this.bodyGenerators = new ArrayList<>());
		generators.forEach(generator -> {
			addElement(generator);
		});
		return this;
	}

	Collection<TypeDeclarationSourceGenerator> getTypeDeclarations() {
		Collection<TypeDeclarationSourceGenerator> types = new ArrayList<>();
		Optional.ofNullable(usedTypes).ifPresent(usedTypes -> types.addAll(usedTypes));
		Optional.ofNullable(bodyGenerators).ifPresent(bodyGenerators -> {
			for (SourceGenerator generator : bodyGenerators) {
				if (generator instanceof AnnotationSourceGenerator) {
					types.addAll(((AnnotationSourceGenerator)generator).getTypeDeclarations());
				}
				if (generator instanceof BodySourceGenerator) {
					types.addAll(((BodySourceGenerator)generator).getTypeDeclarations());
				}
				if (generator instanceof ClassSourceGenerator) {
					types.addAll(((ClassSourceGenerator)generator).getTypeDeclarations());
				}
				if (generator instanceof FunctionSourceGenerator) {
					types.addAll(((FunctionSourceGenerator)generator).getTypeDeclarations());
				}
				if (generator instanceof GenericSourceGenerator) {
					types.addAll(((GenericSourceGenerator)generator).getTypeDeclarations());
				}
				if (generator instanceof TypeDeclarationSourceGenerator) {
					types.addAll(((TypeDeclarationSourceGenerator)generator).getTypeDeclarations());
				}
				if (generator instanceof VariableSourceGenerator) {
					types.addAll(((VariableSourceGenerator)generator).getTypeDeclarations());
				}

			}
		});
		return types;
	}

	/**
	 * Makes the compilation unit, or the code executor, import types used by the code.
	 *
	 * @param classes the types
	 * @return this generator
	 */
	public BodySourceGenerator useType(java.lang.Class<?>... classes) {
		Optional.ofNullable(this.usedTypes).orElseGet(() -> this.usedTypes = new ArrayList<>());
		for (java.lang.Class<?> cls : classes) {
			this.usedTypes.add(TypeDeclarationSourceGenerator.create(cls));
		}
		return this;
	}

	String getStartingDelimiter() {
		return startingDelimiter;
	}

	String getEndingDelimiter() {
		return endingDelimiter;
	}

	String getBodyCode() {
		String elementPrefix = !isEmpty()? this.elementPrefix : null;
		String bodyCode =
			Optional.ofNullable(elementPrefix).orElseGet(() -> "") +
			getOrEmpty(bodyGenerators, Optional.ofNullable(elementSeparator).orElse(EMPTY_SPACE))
			.replaceAll("\n(.)", "\n" + Optional.ofNullable(elementPrefix).orElseGet(() -> "") + "$1");
		return bodyCode;
	}



	/**
	 * Makes the compilation unit, or the code executor, import types used by the code.
	 *
	 * @param classes the fully qualified names of the types
	 * @return this generator
	 */
	public BodySourceGenerator useType(String... classes) {
		Optional.ofNullable(this.usedTypes).orElseGet(() -> this.usedTypes = new ArrayList<>());
		for (String cls : classes) {
			this.usedTypes.add(TypeDeclarationSourceGenerator.create(cls, null));
		}
		return this;
	}

	/**
	 * Makes the compilation unit, or the code executor, import the types in the collections.
	 *
	 * @param classCollections the collections of fully qualified names of types
	 * @return this generator
	 */
	public BodySourceGenerator useTypes(Collection<String>... classCollections) {
		Optional.ofNullable(this.usedTypes).orElseGet(() -> this.usedTypes = new ArrayList<>());
		for (Collection<String> classes : classCollections) {
			for (String cls : classes) {
				this.usedTypes.add(TypeDeclarationSourceGenerator.create(cls, null));
			}
		}
		return this;
	}

	/**
	 * Returns the source code of the block.
	 *
	 * @return the source code
	 */
	@Override
	public String make() {
		return getOrEmpty(startingDelimiter, getBodyCode(), endingDelimiter);
	}

}