package MidiControl.Mocks;

import MidiControl.UserInterface.DTO.UiModelDTO;
import MidiControl.UserInterface.UiModelFactory;

public class MockUiModelFactory extends UiModelFactory {

  public UiModelDTO dto = new UiModelDTO();

  public MockUiModelFactory() {
    super(null, null, null); // safe because we override buildUiModel
  }

  @Override
  public UiModelDTO buildUiModel(String contextId, String suufix) {
    return dto;
  }
}
