/** Theme wala Text - default rang / font ke saath. */
import React from "react";
import { Text, TextProps, StyleSheet } from "react-native";
import { colors, typography } from "@/theme";

/** Props: Text ke saare props + variant (typography style) aur rang. */
export interface ThemedTextProps extends TextProps {
  variant?: keyof typeof typography;
  color?: string;
}

/** ThemedText component. */
export function ThemedText({
  variant = "body1",
  color = colors.textPrimary,
  style,
  children,
  ...props
}: ThemedTextProps) {
  return (
    <Text
      style={[
        typography[variant],
        { color },
        style,
      ]}
      {...props}
    >
      {children}
    </Text>
  );
}

