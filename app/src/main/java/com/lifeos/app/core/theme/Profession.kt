package com.lifeos.app.core.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Every profession gets its own colours, background motif and home card.
 * Health, scan, things and chat stay the same for everyone.
 */
enum class Profession(
    val label: String,
    val accent: Color,
    val accent2: Color,
    val base: Color,
    val hint: String,
    val homeCardTitle: String,
    val homeCardAction: String,
) {
    Doctor(
        label = "Doctor",
        accent = Color(0xFF2DD4BF), accent2 = Color(0xFF38BDF8), base = Color(0xFF04111A),
        hint = "Patients & consults",
        homeCardTitle = "Today's patients", homeCardAction = "Start call",
    ),
    Engineer(
        label = "Software Engineer",
        accent = Color(0xFF60A5FA), accent2 = Color(0xFFA78BFA), base = Color(0xFF060A1A),
        hint = "Tasks, code & calls",
        homeCardTitle = "Sprint today", homeCardAction = "Open tasks",
    ),
    Homemaker(
        label = "Homemaker",
        accent = Color(0xFFFB7185), accent2 = Color(0xFFFBBF24), base = Color(0xFF14090F),
        hint = "Family, home & budget",
        homeCardTitle = "Family today", homeCardAction = "Details",
    ),
    Student(
        label = "Student",
        accent = Color(0xFFA78BFA), accent2 = Color(0xFF22D3EE), base = Color(0xFF0B0718),
        hint = "Classes & exams",
        homeCardTitle = "Today's classes", homeCardAction = "Timetable",
    ),
    Business(
        label = "Business",
        accent = Color(0xFFFBBF24), accent2 = Color(0xFF34D399), base = Color(0xFF0F0C05),
        hint = "Clients & sales",
        homeCardTitle = "Business today", homeCardAction = "Open",
    ),
    Teacher(
        label = "Teacher",
        accent = Color(0xFF4ADE80), accent2 = Color(0xFFFDE68A), base = Color(0xFF05130B),
        hint = "Classes & students",
        homeCardTitle = "Classes today", homeCardAction = "Attendance",
    );

    companion object {
        fun fromKey(key: String?): Profession = entries.firstOrNull { it.name == key } ?: Doctor
    }
}

/** Readable glass for chips, inputs and buttons: mostly-solid base colour with a faint white sheen. */
val Profession.glass: Color
    get() = Color.White.copy(alpha = 0.06f).compositeOver(base.copy(alpha = 0.8f))
