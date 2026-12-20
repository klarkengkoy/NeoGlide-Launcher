package com.smyddevstudio.neoglidelauncher.domain.search

import com.smyddevstudio.neoglidelauncher.domain.model.AppModel
import java.util.Locale
import kotlin.math.abs

object SearchEngine {

    data class SearchResult(
        val apps: List<AppModel> = emptyList(),
        val mathResult: String? = null,
        val showLauncherSettingsShortcut: Boolean = false
    )

    fun search(query: String, apps: List<AppModel>): SearchResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return SearchResult()

        val q = trimmed.lowercase(Locale.getDefault())
        val math = evaluateMath(trimmed)
        val showSettings = q.length >= 2 && (
            "settings".contains(q) ||
                "neoglide".contains(q) ||
                "launcher".contains(q)
            )

        val rankedApps = apps.mapNotNull { app ->
            val labelLower = app.label.lowercase(Locale.getDefault())
            val catDisplayLower = app.category.displayName.lowercase(Locale.getDefault())
            val catNameLower = app.category.name.lowercase(Locale.getDefault())

            val rank = when {
                labelLower.startsWith(q) -> 0
                matchesAcronym(labelLower, q) -> 1
                labelLower.contains(q) -> 2
                catDisplayLower.contains(q) || catNameLower.contains(q) -> 3
                else -> return@mapNotNull null
            }
            Triple(rank, app.lastUsedTime, app)
        }
            .sortedWith(
                compareBy<Triple<Int, Long, AppModel>> { it.first }
                    .thenByDescending { it.second }
                    .thenBy { it.third.label.lowercase(Locale.getDefault()) }
            )
            .map { it.third }

        return SearchResult(
            apps = rankedApps,
            mathResult = math,
            showLauncherSettingsShortcut = showSettings
        )
    }

    private fun matchesAcronym(labelLower: String, queryLower: String): Boolean {
        if (queryLower.length < 2) return false
        val words = labelLower.split(Regex("[\\s\\-_]+")).filter { it.isNotEmpty() }
        if (words.size < 2) return false
        val acronym = buildString {
            words.forEach { append(it[0]) }
        }
        return acronym.startsWith(queryLower)
    }

    /**
     * Safe recursive-descent arithmetic evaluator supporting +, -, *, /, parentheses, and decimals.
     * Returns null unless the query is purely mathematical and includes at least one operator.
     */
    fun evaluateMath(rawQuery: String): String? {
        val expr = rawQuery.replace(" ", "").replace("×", "*").replace("÷", "/")
        if (expr.length < 3) return null
        if (!expr.all { it.isDigit() || it in "+-*/()." }) return null
        if (!expr.any { it in "+-*/" }) return null

        return try {
            val result = MathParser(expr).parse()
            if (!result.isFinite()) return null
            if (abs(result - result.toLong()) < 1e-9) {
                result.toLong().toString()
            } else {
                String.format(Locale.US, "%.4f", result).trimEnd('0').trimEnd('.')
            }
        } catch (_: Exception) {
            null
        }
    }

    private class MathParser(private val input: String) {
        private var pos = 0

        fun parse(): Double {
            val value = parseExpression()
            if (pos != input.length) throw IllegalArgumentException("Unexpected trailing input")
            return value
        }

        private fun parseExpression(): Double {
            var value = parseTerm()
            while (pos < input.length) {
                when (input[pos]) {
                    '+' -> { pos++; value += parseTerm() }
                    '-' -> { pos++; value -= parseTerm() }
                    else -> break
                }
            }
            return value
        }

        private fun parseTerm(): Double {
            var value = parseFactor()
            while (pos < input.length) {
                when (input[pos]) {
                    '*' -> { pos++; value *= parseFactor() }
                    '/' -> {
                        pos++
                        val divisor = parseFactor()
                        if (divisor == 0.0) throw ArithmeticException("Division by zero")
                        value /= divisor
                    }
                    else -> break
                }
            }
            return value
        }

        private fun parseFactor(): Double {
            if (pos >= input.length) throw IllegalArgumentException("Unexpected end of input")
            return when (input[pos]) {
                '+' -> { pos++; parseFactor() }
                '-' -> { pos++; -parseFactor() }
                '(' -> {
                    pos++
                    val value = parseExpression()
                    if (pos >= input.length || input[pos] != ')') {
                        throw IllegalArgumentException("Missing closing parenthesis")
                    }
                    pos++
                    value
                }
                else -> parseNumber()
            }
        }

        private fun parseNumber(): Double {
            val start = pos
            var hasDot = false
            while (pos < input.length) {
                val ch = input[pos]
                if (ch.isDigit()) {
                    pos++
                } else if (ch == '.' && !hasDot) {
                    hasDot = true
                    pos++
                } else {
                    break
                }
            }
            if (start == pos) throw IllegalArgumentException("Expected number")
            return input.substring(start, pos).toDouble()
        }
    }
}
