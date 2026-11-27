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
 * The generator of a generic, that is of a type parameter or of a type argument, such as
 * {@code T extends Comparable<T>} or {@code ? super Number}.
 */
public class GenericSourceGenerator extends SourceGenerator.Abst {

	private static final long serialVersionUID = -7508101348682677540L;

	private Collection<String> outerCode;
	private Collection<AnnotationSourceGenerator> annotations;
	private TypeDeclarationSourceGenerator type;
	private String name;
	private String hirearchyOperator;
	private Collection<TypeDeclarationSourceGenerator> hirearchyElements;

	private GenericSourceGenerator(String name) {
		this.name = name;
	}

	/**
	 * Creates a generic with a name, such as {@code T} or {@code ?}.
	 *
	 * @param name the name
	 * @return the new generator
	 */
	public static GenericSourceGenerator create(String name) {
		return new GenericSourceGenerator(name);
	}

	/**
	 * Creates a generic that is a class, which is imported if it is public.
	 *
	 * @param cls the class
	 * @return the new generator
	 */
	public static GenericSourceGenerator create(Class<?> cls) {
		GenericSourceGenerator generic = new GenericSourceGenerator(cls.getSimpleName());
		generic.type = TypeDeclarationSourceGenerator.create(cls);
		return generic;
	}

	/**
	 * Returns the name of the generic.
	 *
	 * @return the name
	 */
	public String getName() {
		return name;
	}

	/**
	 * Adds code before the generic.
	 *
	 * @param codes the code
	 * @return this generator
	 */
	public GenericSourceGenerator addOuterCode(String... codes) {
		Optional.ofNullable(this.outerCode).orElseGet(() -> this.outerCode = new ArrayList<>());
		for (String code : codes) {
			this.outerCode.add(code);
		}
		return this;
	}

	/**
	 * Adds annotations to the generic.
	 *
	 * @param annotations the annotations
	 * @return this generator
	 */
	public GenericSourceGenerator addAnnotation(AnnotationSourceGenerator... annotations) {
		Optional.ofNullable(this.annotations).orElseGet(() -> this.annotations = new ArrayList<>());
		for (AnnotationSourceGenerator annotation : annotations) {
			this.annotations.add(annotation);
		}
		return this;
	}

	/**
	 * Adds upper bounds to the generic, as in {@code T extends Number & Comparable<T>}.
	 *
	 * @param hirearchyElements the bounds
	 * @return this generator
	 */
	public GenericSourceGenerator expands(TypeDeclarationSourceGenerator... hirearchyElements) {
		hirearchyOperator = "extends";
		this.hirearchyElements = Optional.ofNullable(this.hirearchyElements).orElseGet(ArrayList::new);
		for (TypeDeclarationSourceGenerator hirearchyElement : hirearchyElements) {
			this.hirearchyElements.add(hirearchyElement);
		}
		return this;
	}

	/**
	 * Adds a lower bound to the generic, as in {@code ? super Number}.
	 *
	 * @param hirearchyElement the bound
	 * @return this generator
	 */
	public GenericSourceGenerator parentOf(TypeDeclarationSourceGenerator hirearchyElement) {
		hirearchyOperator = "super";
		this.hirearchyElements = Optional.ofNullable(this.hirearchyElements).orElseGet(ArrayList::new);
		this.hirearchyElements.add(hirearchyElement);
		return this;
	}

	Collection<TypeDeclarationSourceGenerator> getTypeDeclarations() {
		Collection<TypeDeclarationSourceGenerator> types = new ArrayList<>();
		Optional.ofNullable(annotations).ifPresent(annotations -> {
			for (AnnotationSourceGenerator annotation : annotations) {
				types.addAll(annotation.getTypeDeclarations());
			}
		});
		Optional.ofNullable(hirearchyElements).ifPresent(hirearchyElements -> {
			hirearchyElements.forEach(hirearchyElement -> {
				types.addAll(hirearchyElement.getTypeDeclarations());
			});
		});
		Optional.ofNullable(type).ifPresent(hirearchyElement -> {
			types.add(type);
		});
		return types;
	}

	private String getAnnotations() {
		return Optional.ofNullable(annotations).map(annts -> getOrEmpty(annts)).orElseGet(() -> null);
	}

	/**
	 * Returns the source code of the generic.
	 *
	 * @return the source code
	 */
	@Override
	public String make() {
		return getOrEmpty(outerCode, getAnnotations(), name, hirearchyOperator, getOrEmpty(hirearchyElements, " & "));
	}

}
