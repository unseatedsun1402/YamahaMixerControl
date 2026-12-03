package MidiControl.unit.UserInterface.Bank;

import static org.junit.jupiter.api.Assertions.assertTrue;

import MidiControl.ContextModel.BankCatalog;
import org.junit.jupiter.api.Test;

public class UiBankFactoryTest {
  @Test
  void outputBankIncludesMatrixContexts() {
    BankCatalog catalog = new BankCatalog();

    assertTrue(
        catalog.getBank("bank.mixes").getFilters().stream()
            .anyMatch(
                filter ->
                    "matrix".equals(filter.getPrefix())
                        && filter.getType() == MidiControl.ContextModel.ContextType.MATRIX));
  }
}
