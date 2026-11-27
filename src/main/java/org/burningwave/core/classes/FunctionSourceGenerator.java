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
import java.util.Iterator;
import java.util.Optional;

/**
 * The generator of a method or of a constructor, with its modifiers, generics, return type, parameters, exceptions and
 * body. Without a body, the method ends with a semicolon, as an abstract method does.
 */
public class FunctionSourceGenerator extends SourceGenerator.Abst {

	private static final long serialVersionUID = -701718231919943913L;

	private Collection<TypeDeclarationSourceGenerator> usedTypes;
	private Collection<String> outerCode;
	private Collection<AnnotationSourceGenerator> annotations;
	private Collection<TypeDeclarationSourceGenerator> throwables;
	private Integer modifier;
	private boolean defaultFunction;
	private TypeDeclarationSourceGenerator typesDeclaration;
	private TypeDeclarationSourceGenerator returnType;
	private String name;
	private Collection<VariableSourceGenerator> parameters;
	private BodySourceGenerator body;

	private FunctionSourceGenerator(String name) {
		this.name = name;
	}

	/**
	 * Creates the generator of a method.
	 *
	 * @param name the name of the method
	 * @return the new generator
	 */
	public static FunctionSourceGenerator create(String name) {
		return new FunctionSourceGenerator(name);
	}

	/**
	 * Creates the generator of a function without a name, such as a constructor, whose name is set by
	 * {@link ClassSourceGenerator#addConstructor(FunctionSourceGenerator...)}.
	 *
	 * @return the new generator
	 */
	public static FunctionSourceGenerator create() {
		return new FunctionSourceGenerator(null);
	}

	FunctionSourceGenerator setName(String name) {
		this.name = name;
		return this;
	}

	/**
	 * Adds modifiers to the method, combined with the previous ones.
	 *
	 * @param modifier the modifiers, as the constants of {@link java.lang.reflect.Modifier}
	 * @return this generator
	 */
	public FunctionSourceGenerator addModifier(Integer modifier) {
		if (this.modifier == null) {
			this.modifier = modifier;
		} else {
			this.modifier |= modifier;
		}
		return this;
	}

	/**
	 * Makes the method a default method of an interface.
	 *
	 * @return this generator
	 */
	public FunctionSourceGenerator setDefault() {
		this.defaultFunction = true;
		return this;
	}

	/**
	 * Sets the type parameters of a generic method, such as {@code <T>}, through a declaration made of generics.
	 *
	 * @param typesDeclaration the declaration of the type parameters
	 * @return this generator
	 */
	public FunctionSourceGenerator setTypeDeclaration(TypeDeclarationSourceGenerator typesDeclaration) {
		this.typesDeclaration = typesDeclaration;
		return this;
	}

	/**
	 * Sets the return type, which is not imported.
	 *
	 * @param name the simple name of the return type
	 * @return this generator
	 */
	public FunctionSourceGenerator setReturnType(String name) {
		this.returnType = TypeDeclarationSourceGenerator.create(name);
		return this;
	}

	TypeDeclarationSourceGenerator getReturnType() {
		return returnType;
	}

	/**
	 * Sets the return type.
	 *
	 * @param returnType the declaration of the return type
	 * @return this generator
	 */
	public FunctionSourceGenerator setReturnType(TypeDeclarationSourceGenerator returnType) {
		this.returnType = returnType;
		return this;
	}

	/**
	 * Sets as return type a type parameter, such as {@code T}.
	 *
	 * @param returnType the generic, whose name becomes the return type
	 * @return this generator
	 */
	public FunctionSourceGenerator setReturnType(GenericSourceGenerator returnType) {
		return setReturnType(TypeDeclarationSourceGenerator.create(returnType.getName()));
	}

	/**
	 * Sets the return type, which is imported if it is public.
	 *
	 * @param returnType the class of the return type
	 * @return this generator
	 */
	public FunctionSourceGenerator setReturnType(java.lang.Class<?> returnType) {
		this.returnType = TypeDeclarationSourceGenerator.create(returnType);
		return this;
	}

	/**
	 * Adds parameters to the method.
	 *
	 * @param parameters the generators of the parameters
	 * @return this generator
	 */
	public FunctionSourceGenerator addParameter(VariableSourceGenerator... parameters) {
		Optional.ofNullable(this.parameters).orElseGet(() -> this.parameters = new ArrayList<>());
		for (VariableSourceGenerator parameter : parameters) {
			this.parameters.add(parameter.setDelimiter(null));
		}
		return this;
	}

	/**
	 * Adds exceptions to the {@code throws} clause of the method.
	 *
	 * @param throwables the declarations of the exceptions
	 * @return this generator
	 */
	public FunctionSourceGenerator addThrowable(TypeDeclarationSourceGenerator... throwables) {
		Optional.ofNullable(this.throwables).orElseGet(() -> this.throwables = new ArrayList<>());
		for (TypeDeclarationSourceGenerator throwable : throwables) {
			this.throwables.add(throwable);
		}
		return this;
	}

	Collection<VariableSourceGenerator> getParameters() {
		return this.parameters;
	}

	/**
	 * Adds lines of code before the method, such as comments.
	 *
	 * @param codes the lines of code
	 * @return this generator
	 */
	public FunctionSourceGenerator addOuterCodeLine(String... codes) {
		Optional.ofNullable(this.outerCode).orElseGet(() -> this.outerCode = new ArrayList<>());
		for (String code : codes) {
			if (!this.outerCode.isEmpty()) {
				this.outerCode.add("\n" + code);
			} else {
				this.outerCode.add(code);
			}
		}
		return this;
	}

	/**
	 * Adds annotations to the method.
	 *
	 * @param annotations the annotations
	 * @return this generator
	 */
	public FunctionSourceGenerator addAnnotation(AnnotationSourceGenerator... annotations) {
		Optional.ofNullable(this.annotations).orElseGet(() -> this.annotations = new ArrayList<>());
		for (AnnotationSourceGenerator annotation : annotations) {
			this.annotations.add(annotation);
		}
		return this;
	}

	/**
	 * Sets the body of the method.
	 *
	 * @param body the body
	 * @return this generator
	 */
	public FunctionSourceGenerator setBody(BodySourceGenerator body) {
		this.body = body.setDelimiters("{\n", "\n}").setElementPrefix("\t");
		return this;
	}

	/**
	 * Adds code to the body of the method, on the current line.
	 *
	 * @param codes the code
	 * @return this generator
	 */
	public FunctionSourceGenerator addBodyCode(String... codes) {
		Optional.ofNullable(this.body).orElseGet(() -> this.body = BodySourceGenerator.create());
		this.body.addCode(codes);
		return this;
	}

	/**
	 * Adds lines of code to the body of the method.
	 *
	 * @param code the lines of code
	 * @return this generator
	 */
	public FunctionSourceGenerator addBodyCodeLine(String... code) {
		Optional.ofNullable(this.body).orElseGet(() -> this.body = BodySourceGenerator.create());
		this.body.addCodeLine(code);
		return this;
	}

	/**
	 * Adds the code made by source generators to the body of the method.
	 *
	 * @param generators the source generators
	 * @return this generator
	 */
	public FunctionSourceGenerator addBodyElement(SourceGenerator... generators) {
		Optional.ofNullable(this.body).orElseGet(() -> this.body = BodySourceGenerator.create());
		for (SourceGenerator generator : generators) {
			this.body.addElement(generator);
		}
		return this;
	}

	/**
	 * Makes the compilation unit import types used by the method, for example in its body.
	 *
	 * @param classes the types
	 * @return this generator
	 */
	public FunctionSourceGenerator useType(java.lang.Class<?>... classes) {
		Optional.ofNullable(this.usedTypes).orElseGet(() -> this.usedTypes = new ArrayList<>());
		for (Class<?> cls : classes) {
			usedTypes.add(TypeDeclarationSourceGenerator.create(cls));
		}
		return this;
	}

	private String getParametersCode() {
		String paramsCode = "(";
		if (parameters != null) {
			paramsCode += "\n";
			Iterator<VariableSourceGenerator> paramsIterator =  parameters.iterator();
			while (paramsIterator.hasNext()) {
				VariableSourceGenerator param = paramsIterator.next();
				paramsCode += "\t" + param.make().replace("\n", "\n\t");
				if (paramsIterator.hasNext()) {
					paramsCode += COMMA + "\n";
				} else {
					paramsCode += "\n";
				}
			}
		}
		return paramsCode + ")";
	}

	Collection<TypeDeclarationSourceGenerator> getTypeDeclarations() {
		Collection<TypeDeclarationSourceGenerator> types = new ArrayList<>();
		Optional.ofNullable(usedTypes).ifPresent(usedTypes -> {
			types.addAll(usedTypes);
		});
		Optional.ofNullable(typesDeclaration).ifPresent(typesDeclaration -> {
			types.addAll(typesDeclaration.getTypeDeclarations());
		});
		Optional.ofNullable(returnType).ifPresent(returnType -> {
			types.addAll(returnType.getTypeDeclarations());
		});
		Optional.ofNullable(parameters).ifPresent(parameters -> {
			parameters.forEach(parameter -> {
				types.addAll(parameter.getTypeDeclarations());
			});
		});
		Optional.ofNullable(body).ifPresent(body -> {
			types.addAll(body.getTypeDeclarations());
		});
		Optional.ofNullable(annotations).ifPresent(annotations -> {
			for (AnnotationSourceGenerator annotation : annotations) {
				types.addAll(annotation.getTypeDeclarations());
			}
		});
		Optional.ofNullable(throwables).ifPresent(exceptions -> {
			for (TypeDeclarationSourceGenerator annotation : exceptions) {
				types.addAll(annotation.getTypeDeclarations());
			}
		});
		return types;
	}

	private String getAnnotations() {
		return Optional.ofNullable(annotations).map(annts -> getOrEmpty(annts, "\n") +"\n").orElseGet(() -> null);
	}

	private String getThrowables() {
		return Optional.ofNullable(throwables).map(thrws -> "throws "  + getOrEmpty(thrws, ", ")).orElseGet(() -> null);
	}

	private String getModifier() {
		return Optional.ofNullable(modifier).map(mod -> Modifier.toString(this.modifier)).orElseGet(() -> null);
	}

	private String getOuterCode() {
		return Optional.ofNullable(outerCode).map(outerCode ->
			getOrEmpty(outerCode) + "\n"
		).orElseGet(() -> null);
	}

	/**
	 * Returns the source code of the method.
	 *
	 * @return the source code
	 */
	@Override
	public String make() {
		return getOrEmpty(
			getOuterCode(),
			getAnnotations(),
			getModifier(),
			defaultFunction ? "default" : null,
			typesDeclaration,
			returnType,
			name + getParametersCode(),
			getThrowables(),
			body,
			Optional.ofNullable(body).map(mod -> "").orElseGet(() -> ";")
		);
	}
}
