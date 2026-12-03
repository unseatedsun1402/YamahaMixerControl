package MidiControl.Server;

import MidiControl.Services.LocalServiceDiscovery;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.WindowConstants;
import org.springframework.context.ConfigurableApplicationContext;

public class ServerStatusWindow extends JFrame {
  private final ServerShutdown serverShutdown;
  private final String serverUrl;
  private boolean logsAtMaxLevel = false;
  private static final Logger ROOT_LOGGER = Logger.getLogger("");

  public ServerStatusWindow(
      ConfigurableApplicationContext context,
      String ipAddress,
      int port,
      LocalServiceDiscovery discovery,
      String discoveryError) {
    super("Yamaha Mixer Control");
    this.serverShutdown = new ServerShutdown(context, discovery);
    ServerStatus status =
        ServerStatus.running(
            ipAddress, port, discovery == null ? null : discovery.getHostName(), discoveryError);
    this.serverUrl = status.networkAddress();

    setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
    setLayout(new BorderLayout(12, 12));

    JPanel details = new JPanel(new GridLayout(0, 2, 8, 8));
    details.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));
    details.add(new JLabel("Server status:"));
    details.add(new JLabel(status.state()));
    details.add(new JLabel("Network address:"));
    details.add(addressField(status.networkAddress()));
    details.add(new JLabel("Local address:"));
    if (discovery != null) {
      details.add(addressField(status.localAddress()));
    } else {
      details.add(new JLabel(status.localAddress()));
    }
    add(details, BorderLayout.CENTER);

    JButton exitButton = new JButton("Exit");
    exitButton.addActionListener(event -> shutdownApplication());
    
    JButton openBrowserButton = new JButton("Open in Browser");
    openBrowserButton.addActionListener(event -> openServerInBrowser());
    
    JButton toggleLogsButton = new JButton("Max Log Level: OFF");
    toggleLogsButton.addActionListener(event -> toggleMaxLogLevel(toggleLogsButton));
    
    JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
    actions.setBorder(BorderFactory.createEmptyBorder(0, 8, 8, 8));
    actions.add(toggleLogsButton);
    actions.add(openBrowserButton);
    actions.add(exitButton);
    add(actions, BorderLayout.SOUTH);

    addWindowListener(
        new WindowAdapter() {
          @Override
          public void windowClosing(WindowEvent event) {
            shutdownApplication();
          }
        });

    pack();
    setMinimumSize(new Dimension(440, getHeight()));
    setLocationRelativeTo(null);
  }

  private JTextField addressField(String address) {
    JTextField field = new JTextField(address);
    field.setEditable(false);
    field.setBorder(null);
    field.setBackground(getBackground());
    return field;
  }

  private void openServerInBrowser() {
    try {
      URI uri = new URI(serverUrl);
      if (Desktop.isDesktopSupported()) {
        Desktop.getDesktop().browse(uri);
      } else {
        JOptionPane.showMessageDialog(
            this,
            "Desktop is not supported on this platform.",
            "Open in Browser",
            JOptionPane.INFORMATION_MESSAGE);
      }
    } catch (URISyntaxException e) {
      JOptionPane.showMessageDialog(
          this,
          "Invalid server URL: " + e.getMessage(),
          "Open in Browser",
          JOptionPane.ERROR_MESSAGE);
    } catch (IOException e) {
      JOptionPane.showMessageDialog(
          this,
          "Could not open browser: " + e.getMessage(),
          "Open in Browser",
          JOptionPane.ERROR_MESSAGE);
    }
  }

  private void toggleMaxLogLevel(JButton button) {
    logsAtMaxLevel = !logsAtMaxLevel;
    if (logsAtMaxLevel) {
      ROOT_LOGGER.setLevel(Level.ALL);
      button.setText("Max Log Level: ON");
      JOptionPane.showMessageDialog(
          this,
          "Logging level set to ALL (maximum detail).",
          "Log Level Changed",
          JOptionPane.INFORMATION_MESSAGE);
    } else {
      ROOT_LOGGER.setLevel(Level.INFO);
      button.setText("Max Log Level: OFF");
      JOptionPane.showMessageDialog(
          this,
          "Logging level set to INFO (normal).",
          "Log Level Changed",
          JOptionPane.INFORMATION_MESSAGE);
    }
  }

  private void shutdownApplication() {
    IOException discoveryFailure = serverShutdown.shutdown();
    if (discoveryFailure != null) {
      JOptionPane.showMessageDialog(
          this,
          "Could not stop local hostname discovery: " + discoveryFailure.getMessage(),
          "Shutdown warning",
          JOptionPane.WARNING_MESSAGE);
    }
    dispose();
  }
}
