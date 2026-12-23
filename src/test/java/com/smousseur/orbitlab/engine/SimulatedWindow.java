package com.smousseur.orbitlab.engine;

import com.jme3.system.lwjgl.LwjglOffscreenBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryUtil;

/**
 * The window of an application on a computer without a screen: GLFW keeps its state, the request to
 * close it included, and shows nothing.
 */
public final class SimulatedWindow extends LwjglOffscreenBuffer implements AutoCloseable {

  private final long handle;

  public SimulatedWindow() {
    GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_PLATFORM_NULL);
    if (!GLFW.glfwInit()) {
      throw new AssertionError("GLFW did not start");
    }
    handle = open();
  }

  private static long open() {
    GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_NO_API);
    long window = GLFW.glfwCreateWindow(640, 480, "", MemoryUtil.NULL, MemoryUtil.NULL);
    if (window == MemoryUtil.NULL) {
      throw new AssertionError("GLFW opened no window");
    }
    return window;
  }

  /** What the cross and Alt+F4 do. */
  public void pressTheCross() {
    GLFW.glfwSetWindowShouldClose(handle, true);
  }

  public void minimize() {
    GLFW.glfwIconifyWindow(handle);
  }

  public void putAnotherWindowInFront() {
    GLFW.glfwFocusWindow(open());
  }

  public boolean isAskedToClose() {
    return GLFW.glfwWindowShouldClose(handle);
  }

  public boolean isMinimized() {
    return is(GLFW.GLFW_ICONIFIED);
  }

  public boolean isInFront() {
    return is(GLFW.GLFW_FOCUSED);
  }

  private boolean is(int state) {
    return GLFW.glfwGetWindowAttrib(handle, state) == GLFW.GLFW_TRUE;
  }

  @Override
  public long getWindowHandle() {
    return handle;
  }

  /** Closes every window opened here, and leaves GLFW as it was. */
  @Override
  public void close() {
    GLFW.glfwTerminate();
    GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_ANY_PLATFORM);
  }
}
