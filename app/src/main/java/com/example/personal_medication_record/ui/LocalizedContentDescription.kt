package com.example.personal_medication_record.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

// Compose의 입력란과 버튼에 현지화한 접근성 설명을 제공하고 필요하면 하위 의미 정보를 묶는다.
internal fun Modifier.localizedContentDescription(description: String, mergeDescendants: Boolean = false): Modifier =
    semantics(mergeDescendants = mergeDescendants) { contentDescription = description }
