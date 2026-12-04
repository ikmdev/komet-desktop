package dev.ikm.komet.desktop.aboutdialog;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Year;

public class AboutDialogController {

    private static final Logger LOG = LoggerFactory.getLogger(AboutDialogController.class);

    @FXML
    private Label copyrightYearLabel;
    @FXML
    private Label versionLabel;
    @FXML
    private Label publishedDateLabel;

    private BuildInfoProperties buildInfoProperties = new BuildInfoProperties();

    @FXML
    public void initialize() {
        copyrightYearLabel.setText(Integer.toString(Year.now().getValue()));

        // the version a person installed this Komet as, and when it was built; a Komet run from a
        // development tree may have recorded neither
        String version = buildInfoProperties.version();
        versionLabel.setText(version.isBlank() ? "Development version" : version);
        publishedDateLabel.setText(buildInfoProperties.builtAt());
    }

    @FXML
    public void openIkeNetwork() {
        new Thread(() -> {
            try {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create("https://ike.network"));
            } catch (Exception e) {
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("Could not open ike.network", e);
            }
        }, "open-ike-network").start();
    }

}
