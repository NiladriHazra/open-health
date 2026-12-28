package dev.watchtracker.domain

/** Tidies AI text for display: no em/en dashes, single spaces. Safe to apply repeatedly. */
fun String.cleanAi(): String = this
    .replace(" — ", ", ").replace("— ", ", ").replace(" —", ",").replace("—", ", ")
    .replace(" – ", " to ").replace("–", "-")
    .replace(" ,", ",")
    .replace(",,", ",")
