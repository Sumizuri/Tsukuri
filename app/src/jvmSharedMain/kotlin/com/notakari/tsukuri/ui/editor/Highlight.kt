package com.notakari.tsukuri.ui.editor

import androidx.compose.ui.graphics.Color

// The kinds of pieces code is colored by.
enum class TokenKind(val color: Color) {
    Keyword(Color(0xFFC792EA)),
    Text(Color(0xFFA5D6A7)),
    Number(Color(0xFFF2C14E)),
    Comment(Color(0xFF6B7080)),
    Call(Color(0xFF82AAFF)),
    Property(Color(0xFF89DDFF)),
    Key(Color(0xFF89DDFF)),
    Constant(Color(0xFFFF9E64)),
}

// One colored piece of code, from start to end.
class Token(val kind: TokenKind, val start: Int, val end: Int)

// A small hand written lexer for JavaScript and JSON, fast enough to run on every key press.
object Highlight {
    private val keywords = setOf(
        "async", "await", "break", "case", "catch", "class", "const", "continue", "default", "delete", "do", "else",
        "export", "extends", "finally", "for", "function", "if", "import", "in", "instanceof", "let", "new", "of",
        "return", "static", "super", "switch", "this", "throw", "try", "typeof", "var", "void", "while", "yield", "get", "set",
    )
    private val constants = setOf("true", "false", "null", "undefined", "NaN", "Infinity")

    fun tokens(text: CharSequence, json: Boolean): List<Token> {
        val out = ArrayList<Token>(text.length / 6)
        var i = 0
        val n = text.length
        var lastWord: String? = null
        while (i < n) {
            val c = text[i]
            val start = i
            when {
                c == '/' && i + 1 < n && text[i + 1] == '/' -> {
                    val end = lineEnd(text, i)
                    out += Token(TokenKind.Comment, i, end)
                    i = end
                }
                c == '/' && i + 1 < n && text[i + 1] == '*' -> {
                    val close = indexOf(text, "*/", i + 2)
                    val end = if (close < 0) n else close + 2
                    out += Token(TokenKind.Comment, i, end)
                    i = end
                }
                c == '"' || c == '\'' || c == '`' -> {
                    val end = stringEnd(text, i, c)
                    val key = json && c == '"' && nextNonSpace(text, end) == ':'
                    out += Token(if (key) TokenKind.Key else TokenKind.Text, i, end)
                    i = end
                }
                c == '/' && !json && regexAllowed(text, i, lastWord) -> {
                    val end = regexEnd(text, i)
                    out += Token(TokenKind.Text, i, end)
                    i = end
                }
                c.isDigit() || (c == '.' && i + 1 < n && text[i + 1].isDigit()) -> {
                    var end = i + 1
                    while (end < n && (text[end].isLetterOrDigit() || text[end] == '.' || text[end] == '_')) end++
                    out += Token(TokenKind.Number, i, end)
                    i = end
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    var end = i + 1
                    while (end < n && (text[end].isLetterOrDigit() || text[end] == '_' || text[end] == '$')) end++
                    val word = text.substring(i, end)
                    val afterDot = i > 0 && text[i - 1] == '.'
                    val kind = when {
                        word in constants -> TokenKind.Constant
                        json -> null
                        word in keywords && !afterDot -> TokenKind.Keyword
                        nextNonSpace(text, end) == '(' -> TokenKind.Call
                        afterDot -> TokenKind.Property
                        else -> null
                    }
                    if (kind != null) out += Token(kind, i, end)
                    lastWord = word
                    i = end
                    continue
                }
            }
            if (i == start) {
                if (!c.isWhitespace()) lastWord = if (c == ')' || c == ']') ")" else null
                i++
            } else {
                lastWord = null
            }
        }
        return out
    }

    private fun lineEnd(text: CharSequence, from: Int): Int {
        var i = from
        while (i < text.length && text[i] != '\n') i++
        return i
    }

    private fun stringEnd(text: CharSequence, from: Int, quote: Char): Int {
        var i = from + 1
        while (i < text.length) {
            val c = text[i]
            if (c == '\\') i += 2
            else if (c == quote) return i + 1
            else if (c == '\n' && quote != '`') return i
            else i++
        }
        return text.length
    }

    private fun regexAllowed(text: CharSequence, at: Int, lastWord: String?): Boolean {
        if (at + 1 < text.length && (text[at + 1] == '/' || text[at + 1] == '*')) return false
        if (lastWord == ")") return false
        if (lastWord != null) return lastWord in keywords
        var i = at - 1
        while (i >= 0 && text[i].isWhitespace()) i--
        return i < 0 || text[i] in "(,=:[!&|?{};+-*%<>~^"
    }

    private fun regexEnd(text: CharSequence, from: Int): Int {
        var i = from + 1
        var inClass = false
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\\' -> i++
                c == '[' -> inClass = true
                c == ']' -> inClass = false
                c == '/' && !inClass -> {
                    i++
                    while (i < text.length && text[i].isLetter()) i++
                    return i
                }
                c == '\n' -> return i
            }
            i++
        }
        return text.length
    }

    private fun nextNonSpace(text: CharSequence, from: Int): Char? {
        var i = from
        while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
        return text.getOrNull(i)
    }

    private fun indexOf(text: CharSequence, what: String, from: Int): Int {
        var i = from
        while (i <= text.length - what.length) {
            if (text[i] == what[0] && text.regionMatches(i, what, 0, what.length)) return i
            i++
        }
        return -1
    }
}
