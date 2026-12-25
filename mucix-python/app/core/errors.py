"""Domain errors mapped to HTTP responses in ``app.main``."""


class AudioServiceError(Exception):
    """Base class; ``status_code`` is the HTTP status returned to the caller."""

    status_code = 500

    def __init__(self, message: str):
        super().__init__(message)
        self.message = message


class InvalidAudioError(AudioServiceError):
    """The file is missing, unreadable, too large or not decodable audio."""

    status_code = 422


class ProcessingError(AudioServiceError):
    """Separation or analysis failed while processing a valid file."""

    status_code = 500


class ServiceBusyError(AudioServiceError):
    status_code = 503
