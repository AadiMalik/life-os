package com.lifeos.app.core.theme

import com.lifeos.app.R

import androidx.annotation.StringRes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Every profession gets its own colours, background motif and home card.
 * Health, scan, things and chat stay the same for everyone.
 */
enum class Profession(
    @StringRes val label: Int,
    val accent: Color,
    val accent2: Color,
    val base: Color,
    @StringRes val hint: Int,
    @StringRes val homeCardTitle: Int,
    @StringRes val homeCardAction: Int,
) {
    Doctor(
        label = R.string.prof_doctor,
        accent = Color(0xFF2DD4BF), accent2 = Color(0xFF38BDF8), base = Color(0xFF04111A),
        hint = R.string.prof_doctor_hint,
        homeCardTitle = R.string.prof_doctor_card, homeCardAction = R.string.prof_doctor_action,
    ),
    Engineer(
        label = R.string.prof_engineer,
        accent = Color(0xFF60A5FA), accent2 = Color(0xFFA78BFA), base = Color(0xFF060A1A),
        hint = R.string.prof_engineer_hint,
        homeCardTitle = R.string.prof_engineer_card, homeCardAction = R.string.prof_engineer_action,
    ),
    Homemaker(
        label = R.string.prof_homemaker,
        accent = Color(0xFFFB7185), accent2 = Color(0xFFFBBF24), base = Color(0xFF14090F),
        hint = R.string.prof_homemaker_hint,
        homeCardTitle = R.string.prof_homemaker_card, homeCardAction = R.string.prof_homemaker_action,
    ),
    Student(
        label = R.string.prof_student,
        accent = Color(0xFFA78BFA), accent2 = Color(0xFF22D3EE), base = Color(0xFF0B0718),
        hint = R.string.prof_student_hint,
        homeCardTitle = R.string.prof_student_card, homeCardAction = R.string.prof_student_action,
    ),
    Business(
        label = R.string.prof_business,
        accent = Color(0xFFFBBF24), accent2 = Color(0xFF34D399), base = Color(0xFF0F0C05),
        hint = R.string.prof_business_hint,
        homeCardTitle = R.string.prof_business_card, homeCardAction = R.string.prof_business_action,
    ),
    Teacher(
        label = R.string.prof_teacher,
        accent = Color(0xFF4ADE80), accent2 = Color(0xFFFDE68A), base = Color(0xFF05130B),
        hint = R.string.prof_teacher_hint,
        homeCardTitle = R.string.prof_teacher_card, homeCardAction = R.string.prof_teacher_action,
    ),

    /** For everyone else: calm slate and indigo, no job-specific motif. */
    Other(
        label = R.string.prof_other,
        accent = Color(0xFF93C5FD), accent2 = Color(0xFF818CF8), base = Color(0xFF0A0C14),
        hint = R.string.prof_other_hint,
        homeCardTitle = R.string.prof_other_card, homeCardAction = R.string.prof_other_action,
    );

    companion object {
        fun fromKey(key: String?): Profession = entries.firstOrNull { it.name == key } ?: Doctor
    }
}

/** Readable glass for chips, inputs and buttons: mostly-solid base colour with a faint white sheen. */
val Profession.glass: Color
    get() = Color.White.copy(alpha = 0.06f).compositeOver(base.copy(alpha = 0.8f))
