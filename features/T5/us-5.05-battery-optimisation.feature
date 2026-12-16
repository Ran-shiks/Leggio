@T5 @US-5.05
Feature: US-5.05 Keep the server alive despite battery savers
  As the admin
  I want Leggio to ask, once and clearly, to be left running
  So that some phone brands do not kill the server while I read on the PC

  @ui @approved
  Scenario: Explain before asking
    Given I start the server for the first time
    Then I see a short explanation of why Leggio must be excluded from battery optimisation
    And a button that opens the system request

  @ui @approved
  Scenario: Accepted
    Given the explanation is shown
    When I allow the exclusion in the system request
    Then the explanation is not shown again

  @ui @approved
  Scenario: Refused
    Given I refused the exclusion
    When I start the server again
    Then I see the warning "Battery optimisation is on: the server may stop with the screen off"
    And a link to the system settings
