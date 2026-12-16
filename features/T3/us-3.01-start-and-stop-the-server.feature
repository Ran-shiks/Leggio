@T3 @US-3.01
Feature: US-3.01 Start and stop the server
  As the admin
  I want to turn the phone into a server only when I need it
  So that my books are reachable from the PC without being always exposed

  @ui @approved
  Scenario: Start the server
    Given the phone is connected to a Wi-Fi network
    When I tap "Start server"
    Then I see the address, for example "http://192.168.1.23:8080"
    And I see a QR code for the address
    And I see a 6-digit access code
    And a persistent notification "Server running" with a "Stop" button is shown

  @server @approved
  Scenario: Each start creates a new access code
    Given the server was started with the code "481 902"
    When I stop and start the server again
    Then the access code is a new 6-digit code
    And the code "481 902" is no longer accepted

  @ui @approved
  Scenario: The notification shows how long the server has been running
    Given the server has been running for 25 minutes
    Then the notification shows "Running for 25 min"

  @server @approved
  Scenario: Stopping the server closes every session
    Given the server is running
    And a browser is connected as the admin
    When I tap "Stop" in the notification
    Then the browser receives the event "server.stopping" with reason "stop"
    And the server no longer answers on its address
    And the browser's session is no longer valid

  @server @approved
  Scenario: The server uses the configured port
    Given the setting "server.port" is 8090
    When I start the server
    Then the address ends with ":8090"

  @ui @approved
  Scenario: The port is busy
    Given another app is using port 8080
    When I tap "Start server"
    Then I see the message "Port 8080 is busy. Choose another port in the server settings."
    And the server is not running
