package com.smousseur.orbitlab.engine;

import com.jme3.system.JmeContext;
import com.jme3.system.lwjgl.LwjglWindow;
import org.lwjgl.glfw.GLFW;

/**
 * What jME does not offer on the window of the application. Everything here does nothing when the
 * application runs without a window, and is to be called from the render thread.
 */
public final class ApplicationWindow {

  private ApplicationWindow() {}

  /**
   * Takes back the request to close the window, which the cross and Alt+F4 raise. jME reads it
   * after every frame and never lowers it: left up, it would ask again on each of them.
   *
   * @param context the context of the application
   */
  public static void keepOpen(JmeContext context) {
    if (context instanceof LwjglWindow window) {
      GLFW.glfwSetWindowShouldClose(window.getWindowHandle(), false);
    }
  }

  /**
   * Puts the window in front of the user, who may have closed it from the task bar while it was
   * minimized or behind another one.
   *
   * @param context the context of the application
   */
  public static void bringToFront(JmeContext context) {
    if (!(context instanceof LwjglWindow window)) {
      return;
    }
    long handle = window.getWindowHandle();
    if (GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_ICONIFIED) == GLFW.GLFW_TRUE) {
      GLFW.glfwRestoreWindow(handle);
    }
    boolean isShown = GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_VISIBLE) == GLFW.GLFW_TRUE;
    boolean isFocused = GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_FOCUSED) == GLFW.GLFW_TRUE;
    if (isShown && !isFocused) {
      GLFW.glfwFocusWindow(handle);
    }
  }
}
