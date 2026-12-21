package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.simsilica.lemur.focus.FocusNavigationFunctions;
import com.simsilica.lemur.input.Button;
import com.simsilica.lemur.input.InputMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Space and both Enter keys never click the button that holds the focus: what is mapped before
 * Lemur's focus navigation starts is what it leaves alone.
 */
class UiKitKeyboardTest {

  @Test
  void onlyTheGamepadActivatesOnceLemurHasMappedItsDefaults() {
    InputMapper mapper = mapper();

    UiKit.keepActivationOffTheKeyboard(mapper);
    FocusNavigationFunctions.initializeDefaultMappings(mapper);

    assertEquals(List.of(Button.JOYSTICK_BUTTON3), activators(mapper));
  }

  /** What the method works around: left alone, Lemur puts the keys on activation. */
  @Test
  void leftAloneLemurActivatesOnSpaceAndBothEnterKeys() {
    InputMapper mapper = mapper();

    FocusNavigationFunctions.initializeDefaultMappings(mapper);

    List<Object> activators = activators(mapper);
    assertTrue(
        activators.containsAll(
            List.of(KeyInput.KEY_SPACE, KeyInput.KEY_RETURN, KeyInput.KEY_NUMPADENTER)),
        activators.toString());
  }

  private static InputMapper mapper() {
    return new InputMapper(
        new InputManager(new DummyMouseInput(), new DummyKeyInput(), null, null));
  }

  private static List<Object> activators(InputMapper mapper) {
    return mapper.getMappings(FocusNavigationFunctions.F_ACTIVATE).stream()
        .map(InputMapper.Mapping::getPrimaryActivator)
        .toList();
  }
}
