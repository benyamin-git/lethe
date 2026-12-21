package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.controlOutlineColor
import dev.benyamin.lethe.ui.theme.glassField

@Composable
private fun letheFieldColors(): TextFieldColors {
    val colors = LocalLetheColors.current
    val control = controlOutlineColor()
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        errorContainerColor = Color.Transparent,
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = control,
        disabledBorderColor = control.copy(alpha = 0.38f),
        errorBorderColor = colors.error,
        cursorColor = colors.primary,
        errorCursorColor = colors.error,
    )
}

/**
 * House outlined field: the label sits above the box on the glass-field
 * surface, with the control-outline hairline and primary focus/error border.
 */
@Composable
fun LetheTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    isError: Boolean = false,
    shape: Shape = RoundedCornerShape(6.dp),
    textStyle: TextStyle = LocalTextStyle.current,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = letheFieldColors()
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val invalidMessage = stringResource(R.string.field_error_invalid)
    val resolvedTextColor = if (textStyle.color.isSpecified) {
        textStyle.color
    } else {
        colors.resolvedTextColor(enabled, isError, focused)
    }
    val mergedTextStyle = textStyle.merge(TextStyle(color = resolvedTextColor))
    val errorSemantics = if (isError) {
        Modifier.semantics { error(invalidMessage) }
    } else {
        Modifier
    }
    val themeColors = LocalLetheColors.current

    CompositionLocalProvider(LocalTextSelectionColors provides colors.textSelectionColors) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier
                .defaultMinSize(
                    minWidth = OutlinedTextFieldDefaults.MinWidth,
                    minHeight = OutlinedTextFieldDefaults.MinHeight,
                )
                .then(errorSemantics),
            enabled = enabled,
            textStyle = mergedTextStyle,
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(
                if (isError) colors.errorCursorColor else colors.cursorColor,
            ),
            decorationBox = { innerTextField ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (label != null) {
                        Text(
                            text = label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = themeColors.textSecondary,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(
                                minWidth = OutlinedTextFieldDefaults.MinWidth,
                                minHeight = OutlinedTextFieldDefaults.MinHeight,
                            ),
                        propagateMinConstraints = true,
                    ) {
                        OutlinedTextFieldDefaults.DecorationBox(
                            value = value,
                            innerTextField = innerTextField,
                            enabled = enabled,
                            singleLine = singleLine,
                            visualTransformation = visualTransformation,
                            interactionSource = interactionSource,
                            isError = isError,
                            label = null,
                            placeholder = placeholder,
                            leadingIcon = leadingIcon,
                            trailingIcon = trailingIcon,
                            colors = colors,
                            container = {
                                OutlinedTextFieldDefaults.Container(
                                    enabled = enabled,
                                    isError = isError,
                                    interactionSource = interactionSource,
                                    modifier = Modifier.glassField(shape),
                                    colors = colors,
                                    shape = shape,
                                    focusedBorderThickness = 1.dp,
                                    unfocusedBorderThickness = 1.dp,
                                )
                            },
                        )
                    }
                    if (supportingText != null) {
                        Box(modifier = Modifier.padding(top = 4.dp, start = 2.dp)) {
                            supportingText()
                        }
                    }
                }
            },
        )
    }
}

private fun TextFieldColors.resolvedTextColor(
    enabled: Boolean,
    isError: Boolean,
    focused: Boolean,
): Color = when {
    !enabled -> disabledTextColor
    isError -> errorTextColor
    focused -> focusedTextColor
    else -> unfocusedTextColor
}
