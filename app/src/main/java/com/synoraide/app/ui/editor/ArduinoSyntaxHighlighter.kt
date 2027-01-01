package com.synoraide.app.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

class ArduinoSyntaxHighlighter : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        return TransformedText(
            highlightArduinoCode(text.text),
            OffsetMapping.Identity
        )
    }
}

fun highlightArduinoCode(code: String): AnnotatedString {
    val builder = AnnotatedString.Builder(code)
    
    // C++ keywords & built-in constants
    val keywords = setOf(
        "if", "else", "while", "for", "return", "switch", "case", "break", "continue",
        "const", "static", "class", "struct", "new", "delete", "typedef", "define", "include",
        "void", "HIGH", "LOW", "INPUT", "OUTPUT", "INPUT_PULLUP", "LED_BUILTIN", "int", "float",
        "double", "char", "bool", "long", "short", "unsigned", "String", "boolean", "byte", "word"
    )
    
    // Functions and methods
    val functionsAndMethods = setOf(
        "setup", "loop", "pinMode", "digitalWrite", "digitalRead", "analogWrite", "analogRead",
        "delay", "delayMicroseconds", "millis", "micros", "Serial", "begin", "print", "println",
        "available", "read", "write", "analogReadResolution", "analogWriteResolution"
    )

    // Regex for words
    val wordRegex = Regex("[a-zA-Z_][a-zA-Z0-9_]*")
    
    // 1. Highlight words (keywords / functions)
    for (match in wordRegex.findAll(code)) {
        val word = match.value
        val range = match.range
        if (keywords.contains(word)) {
            builder.addStyle(
                SpanStyle(color = Color(0xFFD0BCFF), fontWeight = FontWeight.Bold), // Lavender / Purple
                range.first,
                range.last + 1
            )
        } else if (functionsAndMethods.contains(word)) {
            builder.addStyle(
                SpanStyle(color = Color(0xFF7FCFFF)), // Light Blue / Cyan
                range.first,
                range.last + 1
            )
        } else {
            // Highlight any other word followed by '(' as function call
            val nextCharIndex = range.last + 1
            if (nextCharIndex < code.length) {
                val remaining = code.substring(nextCharIndex)
                if (remaining.trimStart().startsWith("(")) {
                    builder.addStyle(
                        SpanStyle(color = Color(0xFF7FCFFF)), // Light Blue / Cyan
                        range.first,
                        range.last + 1
                    )
                }
            }
        }
    }

    // 2. Highlight Strings and Header/Angle bracket imports
    val stringRegex = Regex("\"[^\"]*\"|'[^']*'|<[a-zA-Z0-9_\\.]+>")
    for (match in stringRegex.findAll(code)) {
        builder.addStyle(
            SpanStyle(color = Color(0xFFC2E7FF)), // Pale Blue
            match.range.first,
            match.range.last + 1
        )
    }

    // 3. Highlight Numbers
    val numberRegex = Regex("\\b\\d+(\\.\\d+)?\\b|\\b0x[0-9a-fA-F]+\\b")
    for (match in numberRegex.findAll(code)) {
        builder.addStyle(
            SpanStyle(color = Color(0xFFFFB4AB)), // Light Red / Coral
            match.range.first,
            match.range.last + 1
        )
    }

    // 4. Highlight Preprocessors
    val preprocessorRegex = Regex("#[a-zA-Z_][a-zA-Z0-9_]*")
    for (match in preprocessorRegex.findAll(code)) {
        builder.addStyle(
            SpanStyle(color = Color(0xFFFFB4AB), fontWeight = FontWeight.Bold), // Light Red / Coral preprocessor
            match.range.first,
            match.range.last + 1
        )
    }

    // 5. Highlight Comments (Single-line & Multi-line)
    val commentRegex = Regex("//.*|/\\*[\\s\\S]*?\\*/")
    for (match in commentRegex.findAll(code)) {
        builder.addStyle(
            SpanStyle(color = Color(0xFF938F99)), // Geometric Muted Gray
            match.range.first,
            match.range.last + 1
        )
    }

    return builder.toAnnotatedString()
}
