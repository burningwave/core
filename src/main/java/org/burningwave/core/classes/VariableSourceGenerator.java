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

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Optional;

/**
 * The generator of a variable: a field, a local variable, a parameter, an enum constant or an element of an annotation,
 * with its modifiers, annotations and value.
 */
public class VariableSourceGenerator extends SourceGenerator.Abst {

	private static final long serialVersionUID = -1218339549136277345L;

	private Collection<String> outerCode;
	private String elementPrefix;
	private Collection<AnnotationSourceGenerator> annotations;
	private String assignmentOperator;
	private String delimiter;
	private Integer modifier;
	private TypeDeclarationSourceGenerator type;
	private String name;
	private BodySourceGenerator valueBody;
	private Collection<TypeDeclarationSourceGenerator> usedTypes;

	private VariableSourceGenerator(TypeDeclarationSourceGenerator type, String name) {
		this.type = type;
		this.name = name;
		this.assignmentOperator = "= ";
		this.delimiter = ";";
	}

	/**
	 * Creates a variable of a class type, which is imported if it is public.
	 *
	 * @param type the type
	 * @param name the name
	 * @return the new generator
	 */
	public static VariableSourceGenerator create(java.lang.Class<?> type, String name) {
		return new VariableSourceGenerator(TypeDeclarationSourceGenerator.create(type), name);
	}

	/**
	 * Creates a variable.
	 *
	 * @param type the declaration of the type
	 * @param name the name
	 * @return the new generator
	 */
	public static VariableSourceGenerator create(TypeDeclarationSourceGenerator type, String name) {
		return new VariableSourceGenerator(type, name);
	}

	/**
	 * Creates a variable without a name, such as an element of a list of values.
	 *
	 * @param type the declaration of the type
	 * @return the new generator
	 */
	public static VariableSourceGenerator create(TypeDeclarationSourceGenerator type) {
		return new VariableSourceGenerator(type, null);
	}

	/**
	 * Creates a variable without a type, such as an enum constant.
	 *
	 * @param name the name
	 * @return the new generator
	 */
	public static VariableSourceGenerator create(String name) {
		return new VariableSourceGenerator(null, name);
	}

	/**
	 * Sets the prefix of each line of the code of the variable, such as an indentation.
	 *
	 * @param elementPrefix the prefix
	 * @return this generator
	 */
	public VariableSourceGenerator setElementPrefix(String elementPrefix) {
		this.elementPrefix = elementPrefix;
		return this;
	}

	/**
	 * Adds modifiers to the variable, combined with the previous ones.
	 *
	 * @param modifier the modifiers, as the constants of {@link java.lang.reflect.Modifier}
	 * @return this generator
	 */
	public VariableSourceGenerator addModifier(Integer modifier) {
		if (this.modifier == null) {
			this.modifier = modifier;
		} else {
			this.modifier |= modifier;
		}
		return this;
	}

	/**
	 * Adds code on the line that precedes the variable, after the code already added there.
	 *
	 * @param code the code
	 * @return this generator
	 */
	public VariableSourceGenerator addOuterCode(String code) {
		Optional.ofNullable(this.outerCode).orElseGet(() -> this.outerCode = new ArrayList<>()).add(code);
		return this;
	}

	/**
	 * Adds a line of code before the variable, such as a comment.
	 *
	 * @param code the line of code
	 * @return this generator
	 */
	public VariableSourceGenerator addOuterCodeLine(String code) {
		Optional.ofNullable(this.outerCode).orElseGet(() -> this.outerCode = new ArrayList<>());
		if (!this.outerCode.isEmpty()) {
			this.outerCode.add("\n" + code);
		} else {
			this.outerCode.add(code);
		}
		return this;
	}

	/**
	 * Adds an annotation to the variable.
	 *
	 * @param annotation the annotation
	 * @return this generator
	 */
	public VariableSourceGenerator addAnnotation(AnnotationSourceGenerator annotation) {
		Optional.ofNullable(this.annotations).orElseGet(() -> this.annotations = new ArrayList<>()).add(annotation);
		return this;
	}

	Collection<TypeDeclarationSourceGenerator> getTypeDeclarations() {
		Collection<TypeDeclarationSourceGenerator> types = new ArrayList<>();
		Optional.ofNullable(annotations).ifPresent(annotations -> {
			for (AnnotationSourceGenerator annotation : annotations) {
				types.addAll(annotation.getTypeDeclarations());
			}
		});
		Optional.ofNullable(type).ifPresent(type -> {
			types.addAll(type.getTypeDeclarations());
		});
		Optional.ofNullable(valueBody).ifPresent(valueBody -> {
			types.addAll(valueBody.getTypeDeclarations());
		});
		Optional.ofNullable(usedTypes).ifPresent(usedTypes ->
			types.addAll(usedTypes)
		);
		return types;
	}

	/**
	 * Sets the value of the variable: the code after the assignment operator or, for an enum constant, the code after
	 * its name, such as {@code (1, 2)}.
	 *
	 * @param value the source code of the value
	 * @return this generator
	 */
	public VariableSourceGenerator setValue(String value) {
		return setValue(BodySourceGenerator.createSimple().addCode(value));
	}

	/**
	 * Sets the value of the variable through a body source generator.
	 *
	 * @param valueGenerator the generator of the value
	 * @return this generator
	 */
	public VariableSourceGenerator setValue(BodySourceGenerator valueGenerator) {
		this.valueBody = valueGenerator;
		return this;
	}

	VariableSourceGenerator setAssignementOperator(String operator) {
		this.assignmentOperator = operator;
		return this;
	}

	VariableSourceGenerator setDelimiter(String separator) {
		this.delimiter = separator;
		return this;
	}

	/**
	 * Makes the compilation unit import types used by the variable, for example in its value.
	 *
	 * @param classes the types
	 * @return this generator
	 */
	public VariableSourceGenerator useType(java.lang.Class<?>... classes) {
		Optional.ofNullable(this.usedTypes).orElseGet(() -> this.usedTypes = new ArrayList<>());
		for (java.lang.Class<?> cls : classes) {
			this.usedTypes.add(TypeDeclarationSourceGenerator.create(cls));
		}
		return this;
	}

	private String getAnnotations() {
		return Optional.ofNullable(annotations).map(annts -> getOrEmpty(annts, "\n") +"\n").orElseGet(() -> null);
	}

	/**
	 * Returns the source code of the variable.
	 *
	 * @return the source code
	 */
	@Override
	public String make() {
		String bodyCode = Optional.ofNullable(elementPrefix).orElseGet(() -> "") + getOrEmpty(
			Optional.ofNullable(outerCode).map(oc ->
				getOrEmpty(outerCode) + "\n"
			).orElseGet(() -> null),
			getAnnotations(),
			Optional.ofNullable(modifier).map(mod -> Modifier.toString(this.modifier)).orElseGet(() -> null),
			type,
			name,
			Optional.ofNullable(valueBody).map(value -> assignmentOperator + value).orElseGet(() -> null)
		) + Optional.ofNullable(delimiter).orElseGet(() -> "");
		if (elementPrefix != null) {
			bodyCode = bodyCode.replaceAll("\n(.)", "\n" + elementPrefix + "$1");
		}
		return bodyCode;
	}
}
