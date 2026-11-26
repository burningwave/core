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
/**
 * The components that handle classes: they search them in the class paths, access their members, generate, compile and
 * load them, and execute source code.
 * <ul>
 * <li>The hunters, that is {@link ClassHunter}, {@link ClassPathHunter} and {@link ByteCodeHunter}, search the class
 * paths for classes according to a {@link SearchConfig}, which sets the paths to scan and the {@link ClassCriteria}
 * that filters the classes.</li>
 * <li>{@link Fields}, {@link Methods} and {@link Constructors} find the members of classes, filtered through
 * {@link FieldCriteria}, {@link MethodCriteria} and {@link ConstructorCriteria}, and access them also when they are not
 * accessible.</li>
 * <li>The source generators, such as {@link UnitSourceGenerator}, {@link ClassSourceGenerator} and
 * {@link FunctionSourceGenerator}, build source code; the {@link ClassFactory} compiles it through the
 * {@link JavaMemoryCompiler} and loads the classes, while the {@link CodeExecutor} executes code.</li>
 * <li>{@link MemoryClassLoader} and {@link PathScannerClassLoader} are the class loaders of the library.</li>
 * </ul>
 * The dynamic components of this package are supplied by a {@link org.burningwave.core.assembler.ComponentSupplier},
 * the static ones by the {@link org.burningwave.core.assembler.StaticComponentContainer}.
 */
package org.burningwave.core.classes;
