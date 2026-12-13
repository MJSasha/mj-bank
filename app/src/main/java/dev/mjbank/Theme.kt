package dev.mjbank

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val BankBlue=Color(0xFF94B8FF)
private val Ink=Color(0xFF161622)
private val DarkSurface=Color(0xFF222232)
private val DarkHigh=Color(0xFF2B2C40)
private val Paper=Color(0xFFF6F8FC)
private val LightSurface=Color(0xFFEAF0F8)
private val LightHigh=Color(0xFFDFE6F1)
private val DeepBlue=Color(0xFF254E8E)
private val Dark=darkColorScheme(
    primary=BankBlue,onPrimary=Ink,primaryContainer=Color(0xFF293953),onPrimaryContainer=BankBlue,
    secondary=BankBlue,onSecondary=Ink,secondaryContainer=DarkHigh,onSecondaryContainer=Color(0xFFF4F4FA),
    tertiary=Color(0xFFA9C8FF),onTertiary=Ink,tertiaryContainer=Color(0xFF293953),onTertiaryContainer=Color(0xFFA9C8FF),
    background=Ink,surface=DarkSurface,surfaceVariant=DarkHigh,surfaceTint=BankBlue,
    surfaceContainer=DarkSurface,surfaceContainerLow=DarkSurface,surfaceContainerHigh=DarkHigh,surfaceContainerHighest=DarkHigh,surfaceContainerLowest=Ink,
    onSurface=Color(0xFFF4F4FA),onBackground=Color(0xFFF4F4FA),onSurfaceVariant=Color(0xFFB6BACD),outline=Color(0xFF777A92),
    error=Color(0xFFFFB4AB),onError=Color(0xFF690005),errorContainer=Color(0xFF93000A),onErrorContainer=Color(0xFFFFDAD6))
private val Light=lightColorScheme(
    primary=DeepBlue,onPrimary=Color.White,primaryContainer=Color(0xFFD4E3FF),onPrimaryContainer=DeepBlue,
    secondary=DeepBlue,onSecondary=Color.White,secondaryContainer=LightHigh,onSecondaryContainer=Color(0xFF172237),
    tertiary=Color(0xFF254E8E),onTertiary=Color.White,tertiaryContainer=Color(0xFFCCDEFF),onTertiaryContainer=Color(0xFF254E8E),
    background=Paper,surface=LightSurface,surfaceVariant=LightHigh,surfaceTint=DeepBlue,
    surfaceContainer=LightSurface,surfaceContainerLow=LightSurface,surfaceContainerHigh=LightHigh,surfaceContainerHighest=LightHigh,surfaceContainerLowest=Paper,
    onSurface=Color(0xFF172237),onBackground=Color(0xFF172237),onSurfaceVariant=Color(0xFF48586D),outline=Color(0xFF6E7D92),
    error=Color(0xFF942922),onError=Color.White,errorContainer=Color(0xFFFFDAD6),onErrorContainer=Color(0xFF410002))
private val BankShapes=Shapes(extraSmall=RoundedCornerShape(12.dp),small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(16.dp),large=RoundedCornerShape(20.dp),extraLarge=RoundedCornerShape(28.dp))
private val BankTypography=Typography(
    headlineLarge=TextStyle(fontFamily=FontFamily.SansSerif,letterSpacing=(-.7).sp,fontWeight=FontWeight.Bold,fontSize=34.sp,lineHeight=40.sp),
    headlineMedium=TextStyle(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.Bold,fontSize=28.sp,lineHeight=36.sp),
    titleLarge=TextStyle(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.Bold,fontSize=22.sp,lineHeight=28.sp),
    titleMedium=TextStyle(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.Medium,fontSize=18.sp,lineHeight=24.sp),
    bodyLarge=TextStyle(fontFamily=FontFamily.SansSerif,fontSize=16.sp,lineHeight=24.sp),
    bodyMedium=TextStyle(fontFamily=FontFamily.SansSerif,fontSize=14.sp,lineHeight=20.sp),
    bodySmall=TextStyle(fontFamily=FontFamily.SansSerif,fontSize=12.sp,lineHeight=16.sp),
    labelLarge=TextStyle(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.Medium,fontSize=14.sp,lineHeight=20.sp))

@Composable internal fun isBankDark(theme: String): Boolean =
    theme == "dark" || theme == "system" && isSystemInDarkTheme()

@Composable fun BankTheme(theme:String,content:@Composable ()->Unit) { MaterialTheme(colorScheme=if(isBankDark(theme)) Dark else Light,typography=BankTypography,shapes=BankShapes,content=content) }
