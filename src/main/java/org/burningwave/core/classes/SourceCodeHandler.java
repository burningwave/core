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

import static org.burningwave.core.assembler.StaticComponentContainer.Strings;

import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.burningwave.core.Component;


/**
 * Utility methods for source code: it extracts the name of the class declared by a compilation unit and its imports,
 * and numbers the lines of the code. The component is supplied by
 * {@link org.burningwave.core.assembler.StaticComponentContainer#SourceCodeHandler}.
 */
public class SourceCodeHandler implements Component {

	private SourceCodeHandler() {}

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#SourceCodeHandler}.
	 *
	 * @return the new component
	 */
	public static SourceCodeHandler create() {
		return new SourceCodeHandler();
	}

	/**
	 * Returns the fully qualified name of the first class, interface or enum declared at the start of a line of a
	 * compilation unit.
	 *
	 * @param classCode the source code of the compilation unit
	 * @return the fully qualified name of the class
	 */
	public String extractClassName(String classCode) {
		return
			Optional.ofNullable(
				Strings.extractAllGroups(
					Pattern.compile("(package)\\s*([[a-zA-Z0-9\\s]*\\.?]*)"), classCode
				).get(2).get(0)
			).map(
				value -> value + "."
			).orElse("") +
			Strings.extractAllGroups(
				Pattern.compile("(?<=\\n|\\A)(?:public\\s*)?(class|interface|enum)\\s*([^\\n\\s<]*)"), classCode
			).get(2).get(0);
	}

	/**
	 * Returns the imports of a compilation unit: for a static import, the name of the class that contains the imported
	 * member.
	 *
	 * @param classCode the source code of the compilation unit
	 * @return the names in the imports
	 */
	public Collection<String> extractImports(String classCode) {
		Collection<String> imports = Strings.extractAllGroups(
			Pattern.compile("import\\s+(.*?)\\s*;"), classCode
		).get(1);
		Collection<String> finalImports = new HashSet<>();
		for (String className : imports) {
			if (className.startsWith("static")) {
				className = className.replaceAll("static\\s+", "");
				className = className.substring(0, className.lastIndexOf("."));
			}
			finalImports.add(className);
		}

		return finalImports;
	}

	/**
	 * Adds the number of each line at its start, as {@link #addLineCounter(String)} does, to some sources.
	 *
	 * @param sources the sources
	 * @return the numbered sources
	 */
	public Collection<String> addLineCounter(Collection<String> sources) {
		return sources.stream().map(source -> addLineCounter(source)).collect(Collectors.toList());
	}

	/**
	 * Adds the number of each line at its start, so that the source can be read in a log.
	 *
	 * @param source the source
	 * @return the numbered source
	 */
	public String addLineCounter(String source) {
		StringBuffer newSource = new StringBuffer();
		String[] lines = source.split("\n");
		int maxDigitCount = 0;
		int totalLines = lines.length;
		while(totalLines > 0) {
			totalLines = totalLines / 10;
			++maxDigitCount;
		}
		for (int lineCounter = 1; lineCounter <= lines.length; lineCounter++) {
			newSource.append(String.format(" %0" + maxDigitCount + "d", lineCounter) + " | \t" + lines[lineCounter - 1] + "\n");
		}
		return newSource.substring(0, newSource.length() -1);
	}


	/**
	 * Does nothing: the component has no resources to release.
	 */
	@Override
	public void close() {}
}