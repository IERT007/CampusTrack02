package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================================
// CALIPER v2.1 — COLOROS / OXYGENOS MINIMAL LIGHT & DARK PALETTES (5 PRESETS)
// ============================================================================

// --- DARK MODE PRESETS (Deep layered tonal canvas #090A0F + #14161F cards) ---

// 1. Obsidian Ice (Dark)
val ObsidianIceBg = Color(0xFF090A0F)
val ObsidianIceSurface = Color(0xFF14161F)
val ObsidianIceSurfaceVariant = Color(0xFF1C1F2B)
val ObsidianIceBorder = Color(0x18FFFFFF)
val ObsidianIceAccent = Color(0xFF38BDF8)
val ObsidianIceTextPrimary = Color(0xFFF8FAFC)
val ObsidianIceTextSecondary = Color(0xFF94A3B8)
val ObsidianIceSafe = Color(0xFF34D399)
val ObsidianIceWarn = Color(0xFFF59E0B)
val ObsidianIceDanger = Color(0xFFEF4444)
val ObsidianIceOffSlate = Color(0xFF64748B)

// 2. Carbon Mint (Dark)
val CarbonMintBg = Color(0xFF090C0E)
val CarbonMintSurface = Color(0xFF13181C)
val CarbonMintSurfaceVariant = Color(0xFF1B2228)
val CarbonMintBorder = Color(0x18FFFFFF)
val CarbonMintAccent = Color(0xFF2DD4BF)
val CarbonMintTextPrimary = Color(0xFFF0FDFA)
val CarbonMintTextSecondary = Color(0xFF94A3B8)
val CarbonMintSafe = Color(0xFF34D399)
val CarbonMintWarn = Color(0xFFFBBF24)
val CarbonMintDanger = Color(0xFFF87171)
val CarbonMintOffSlate = Color(0xFF64748B)

// 3. Midnight Indigo (Dark)
val MidnightIndigoBg = Color(0xFF090A12)
val MidnightIndigoSurface = Color(0xFF131624)
val MidnightIndigoSurfaceVariant = Color(0xFF1C2034)
val MidnightIndigoBorder = Color(0x18FFFFFF)
val MidnightIndigoAccent = Color(0xFF818CF8)
val MidnightIndigoTextPrimary = Color(0xFFEEF2FF)
val MidnightIndigoTextSecondary = Color(0xFF9CA3AF)
val MidnightIndigoSafe = Color(0xFF34D399)
val MidnightIndigoWarn = Color(0xFFFBBF24)
val MidnightIndigoDanger = Color(0xFFFB7185)
val MidnightIndigoOffSlate = Color(0xFF64748B)

// 4. Warm Graphite (Dark)
val WarmGraphiteBg = Color(0xFF0F0E0D)
val WarmGraphiteSurface = Color(0xFF191715)
val WarmGraphiteSurfaceVariant = Color(0xFF23201D)
val WarmGraphiteBorder = Color(0x18FFFFFF)
val WarmGraphiteAccent = Color(0xFFF59E0B)
val WarmGraphiteTextPrimary = Color(0xFFFAFAF9)
val WarmGraphiteTextSecondary = Color(0xFFA8A29E)
val WarmGraphiteSafe = Color(0xFF4ADE80)
val WarmGraphiteWarn = Color(0xFFF59E0B)
val WarmGraphiteDanger = Color(0xFFF87171)
val WarmGraphiteOffSlate = Color(0xFF78716C)

// 5. Pure Monochrome (Dark)
val PureMonoBg = Color(0xFF000000)
val PureMonoSurface = Color(0xFF111215)
val PureMonoSurfaceVariant = Color(0xFF1A1C21)
val PureMonoBorder = Color(0x20FFFFFF)
val PureMonoAccent = Color(0xFFF8FAFC)
val PureMonoTextPrimary = Color(0xFFFFFFFF)
val PureMonoTextSecondary = Color(0xFFB4BCC8)
val PureMonoSafe = Color(0xFFE2E8F0)
val PureMonoWarn = Color(0xFFCBD5E1)
val PureMonoDanger = Color(0xFFF87171)
val PureMonoOffSlate = Color(0xFF64748B)

// --- LIGHT MODE TOKENS (Crisp #F5F6FA canvas + #FFFFFF cards + deep slate ink) ---
val LightCanvasBg = Color(0xFFF5F6FA)
val LightCardSurface = Color(0xFFFFFFFF)
val LightControlSurfaceVariant = Color(0xFFEEF0F6)
val LightNeutralBorder = Color(0x140F172A)
val LightTextPrimary = Color(0xFF0F172A)
val LightTextSecondary = Color(0xFF64748B)
val LightSafeGreen = Color(0xFF059669)
val LightWarnAmber = Color(0xFFD97706)
val LightDangerRed = Color(0xFFDC2626)
val LightOffSlate = Color(0xFF64748B)

val LightObsidianIceAccent = Color(0xFF0284C7)
val LightCarbonMintAccent = Color(0xFF0D9488)
val LightMidnightIndigoAccent = Color(0xFF4F46E5)
val LightWarmGraphiteBg = Color(0xFFF7F6F3)
val LightWarmGraphiteVariant = Color(0xFFEFEDE8)
val LightWarmGraphiteAccent = Color(0xFFD97706)
val LightPureMonoAccent = Color(0xFF111827)

// ============================================================================
// BACKWARDS-COMPATIBLE TOKEN ALIASES (For secondary dialogs & widgets)
// ============================================================================
val MonochromePureBlack = ObsidianIceBg
val MonochromeObsidian = ObsidianIceSurface
val MonochromeSurface = ObsidianIceSurface
val MonochromeCardFill = ObsidianIceSurfaceVariant
val MonochromeCardBorder = ObsidianIceBorder
val MonochromePureWhite = Color(0xFFFFFFFF)
val MonochromeSilverGray = Color(0xFFCBD5E1)
val MonochromeMutedGray = Color(0xFF94A3B8)

val PsychologyDarkSlate = ObsidianIceBg
val PsychologySurface = ObsidianIceSurface
val PsychologyCardSurface = ObsidianIceSurfaceVariant
val PsychologyGreen = ObsidianIceSafe
val PsychologyGreenDark = Color(0xFF10B981)
val PsychologyBlue = ObsidianIceAccent
val PsychologyTeal = CarbonMintAccent
val PsychologyOrange = Color(0xFFF97316)
val PsychologyAmber = ObsidianIceWarn
val PsychologyRed = ObsidianIceDanger
val PsychologyGold = Color(0xFFEAB308)

val AmoledBackground = ObsidianIceBg
val AmoledSurface = ObsidianIceSurface
val AmoledCardSurface = ObsidianIceSurfaceVariant
val AmoledCardSurfaceElevated = Color(0xFF1C1F2B)

val GlassBorderTop = ObsidianIceBorder
val GlassBorderBottom = Color.Transparent
val GlassFill = ObsidianIceSurface
val GlassFillStrong = ObsidianIceSurfaceVariant
val GlassFillLight = Color.White.copy(alpha = 0.03f)

val VelvetSageEmerald = ObsidianIceSafe
val SageMint = ObsidianIceSafe
val IceBlue = ObsidianIceAccent
val MutedAmber = ObsidianIceWarn
val MutedChampagneAmber = ObsidianIceWarn
val SoftCoral = ObsidianIceDanger
val SoftCoralRose = ObsidianIceDanger
val SlateTeal = CarbonMintAccent
val ArchitecturalTitanium = ObsidianIceTextSecondary
val SlateAccent = MonochromeSilverGray

val NeonCyan = ObsidianIceAccent
val NeonEmerald = ObsidianIceSafe
val ElectricViolet = MidnightIndigoAccent
val IceSky = ObsidianIceAccent
val WarningAmber = ObsidianIceWarn
val DangerRed = ObsidianIceDanger
val ChillGreen = ObsidianIceSafe

val TextPrimary = ObsidianIceTextPrimary
val TextSecondary = MonochromeSilverGray
val TextMuted = ObsidianIceTextSecondary

val StrictRed = ObsidianIceDanger
val ModerateAmber = ObsidianIceWarn
val ChillEmerald = ObsidianIceSafe
