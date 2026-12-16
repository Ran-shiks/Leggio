@T3 @US-3.13 @manual
Feature: US-3.13 Checklist with a real phone and a real PC
  As the admin
  I want to try T3 with my own devices
  So that I know the server works at home and on the go

  @approved
  Scenario: Home Wi-Fi
    Given the phone and the PC are on the home Wi-Fi
    When I start the server and open the address on the PC
    Then I can enter with the code, approve the PC and read a book

  @approved
  Scenario: Phone hotspot
    Given the PC is connected to the phone's hotspot
    When I start the server and open the address on the PC
    Then I can read a book and highlight it from the PC

  @approved
  Scenario: Screen off
    Given the server is running and I am reading on the PC
    When the phone screen stays off for 20 minutes
    Then the PC can still turn pages and save highlights

  @approved
  Scenario: QR code from a tablet
    When I scan the QR code with a tablet
    Then the tablet opens the entry page of Leggio
