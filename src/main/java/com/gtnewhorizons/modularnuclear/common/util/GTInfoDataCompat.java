package com.gtnewhorizons.modularnuclear.common.util;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.List;

import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

/*-
Note [GTNH 2.9.3 scanner info data compat] (generated)
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
GT5-Unofficial in GTNH 2.10 (daily 914, 5.09.55.102) changed IGregTechDeviceInformation.getInfoData from
`String[] getInfoData()` to `void getInfoData(List<IChatComponent> info)`, and `getExtraInfoData(List<String>)`
to `getExtraInfoData(List<IChatComponent>)`.

ModularNuclear builds a single jar for both GTNH 2.10 dailies and GTNH 2.9.3+.  Because the two `getInfoData`
overloads have distinct descriptors, each machine implements `@Override public void getInfoData(List<IChatComponent>)`
for GTNH 2.10 alongside a non-annotated `public String[] getInfoData()` compat shim for GTNH 2.9.3
(// Compat: GTNH 2.9.3, mgomezch/ModularNuclear#50).

Wrinkle: a subclass that delegates to `super.getInfoData(...)` (MTEPressurizedHeatExchanger) cannot emit a direct
`invokespecial` to `MTEMultiBlockBase.getInfoData(List)` or `MTEMultiBlockBase.getInfoData()` without failing
`tools/linkcheck` against the other pack.  `appendSuperInfoData` and `superInfoDataLegacy` resolve the superclass
method through `MethodHandles.Lookup.findSpecial` instead, so both packs link cleanly and invoke the right super
implementation at runtime without recursing into the subclass override.
*/
// Compat: GTNH 2.9.3, mgomezch/ModularNuclear#50
public final class GTInfoDataCompat {

    private GTInfoDataCompat() {}

    /** Appends plain-text scanner lines as chat components for GTNH 2.10's {@code getInfoData(List)}. */
    public static void addLines(List<IChatComponent> info, String[] lines) {
        for (String line : lines) {
            info.add(new ChatComponentText(line));
        }
    }

    /** Appends plain-text scanner lines as chat components for GTNH 2.10's {@code getInfoData(List)}. */
    public static void addLines(List<IChatComponent> info, List<String> lines) {
        for (String line : lines) {
            info.add(new ChatComponentText(line));
        }
    }

    /**
     * Resolves {@code MTEMultiBlockBase.getInfoData(List)} via {@code findSpecial} for GTNH 2.10 without emitting a
     * direct {@code invokespecial} reference that would fail link checks against GTNH 2.9.3.
     */
    public static MethodHandle findSuperInfoData210(MethodHandles.Lookup lookup, Class<?> caller) {
        try {
            return lookup.findSpecial(
                MTEMultiBlockBase.class,
                "getInfoData",
                MethodType.methodType(void.class, List.class),
                caller);
        } catch (NoSuchMethodException | IllegalAccessException e) {
            return null;
        }
    }

    /**
     * Resolves {@code MTEMultiBlockBase.getInfoData()} via {@code findSpecial} for GTNH 2.9.3 without emitting a
     * direct {@code invokespecial} reference that would fail link checks against GTNH 2.10.
     */
    public static MethodHandle findSuperInfoDataLegacy(MethodHandles.Lookup lookup, Class<?> caller) {
        try {
            return lookup
                .findSpecial(MTEMultiBlockBase.class, "getInfoData", MethodType.methodType(String[].class), caller);
        } catch (NoSuchMethodException | IllegalAccessException e) {
            return null;
        }
    }

    /** Invokes the resolved GTNH 2.10 {@code super.getInfoData(info)} handle if present. */
    public static void invokeSuper210(MethodHandle handle, MTEMultiBlockBase self, List<IChatComponent> info) {
        if (handle == null) {
            return;
        }
        try {
            handle.invoke(self, info);
        } catch (Throwable t) {
            Swallowed.note(t);
        }
    }

    /** Invokes the resolved GTNH 2.9.3 {@code super.getInfoData()} handle if present and adds its lines. */
    public static void appendSuperLegacy(MethodHandle handle, MTEMultiBlockBase self, List<String> out) {
        if (handle == null) {
            return;
        }
        try {
            String[] lines = (String[]) handle.invoke(self);
            if (lines != null) {
                out.addAll(Arrays.asList(lines));
            }
        } catch (Throwable t) {
            Swallowed.note(t);
        }
    }
}
